from datetime import date
from decimal import Decimal
from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError, SQLAlchemyError

from database import engine
from routers.session import require_user_id
from services.ejecucion_presupuestaria import consultar_ejecucion

router = APIRouter()
BudgetAmount = Annotated[Decimal, Field(gt=0, max_digits=19, decimal_places=2)]
BUDGET_UNIQUE_INDEXES = {"budgets_general", "budgets_category_all_accounts", "budgets_category_by_account"}

LOCK_BUDGET_SQL = text("""
    SELECT status, amount FROM qori.budgets
    WHERE id = :budget_id AND user_id = :user_id
    FOR UPDATE
""")


class CreateBudgetRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    category_id: UUID | None = None
    account_id: UUID | None = None
    general: bool = False
    month_start: date
    currency: Literal["PEN", "USD"]
    amount: BudgetAmount

    # Impide combinar el alcance general con una categoría o cuenta específica.
    @model_validator(mode="after")
    def validar_alcance(self):
        if self.general and (self.category_id is not None or self.account_id is not None):
            raise ValueError("El presupuesto general abarca todas las categorías y cuentas.")
        if not self.general and self.category_id is None:
            raise ValueError("Selecciona una categoría o el alcance general.")
        return self

    # Exige que el periodo del presupuesto comience el primer día del mes.
    @field_validator("month_start")
    @classmethod
    def validate_month_start(cls, value: date) -> date:
        if value.day != 1:
            raise ValueError("El periodo debe empezar el primer día del mes.")
        return value


class UpdateBudgetRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    amount: BudgetAmount
    previous_amount: BudgetAmount


class BudgetResponse(BaseModel):
    id: UUID
    category_id: UUID | None
    category_name: str | None
    account_id: UUID | None
    account_name: str | None
    month_start: date
    currency: Literal["PEN", "USD"]
    amount: Decimal
    status: Literal["ACTIVE", "INACTIVE"]


# Serializa cambios de presupuestos que comparten categoría, mes y moneda.
def bloquear_ambito(connection, user_id, category_id, month_start, currency):
    if category_id is not None:
        # La misma clave protege incluso cuando todavía no existe el presupuesto general.
        clave = f"presupuestos:{user_id}:{category_id}:{month_start}:{currency}"
        connection.execute(text("""
            SELECT pg_advisory_xact_lock(hashtextextended(CAST(:key AS text), 0))
        """), {"key": clave})


# Bloquea el ámbito y la fila del presupuesto antes de editar su estado o importe.
def bloquear_presupuesto(connection, params):
    ambito = connection.execute(text("""
        SELECT b.category_id, b.month_start, b.currency, b.account_id, c.name AS category_name
        FROM qori.budgets b
        LEFT JOIN qori.categories c ON c.id = b.category_id
             AND (c.is_system OR c.user_id = b.user_id)
        WHERE b.id = :budget_id AND b.user_id = :user_id
    """), params).mappings().one_or_none()
    if ambito is None:
        raise HTTPException(404, "No se encontró el presupuesto.")

    # Los campos del ámbito son inmutables. Se toma el bloqueo común antes del de fila.
    bloquear_ambito(connection, params["user_id"], ambito["category_id"], ambito["month_start"], ambito["currency"])
    fila = connection.execute(LOCK_BUDGET_SQL, params).mappings().one_or_none()
    if fila is None:
        raise HTTPException(404, "No se encontró el presupuesto.")
    return ambito, fila


# Rechaza límites por cuenta cuya suma supere el presupuesto general de la categoría.
def validar_limite(connection, user_id, ambito, presupuesto_id, importe, nombre_categoria):
    if ambito["category_id"] is None:
        return

    filas = connection.execute(text("""
        SELECT account_id, amount FROM qori.budgets
        WHERE user_id = :user_id AND category_id = :category_id
          AND month_start = :month_start AND currency = :currency
          AND status = 'ACTIVE' AND id <> :budget_id
    """), {
        "user_id": user_id,
        "category_id": ambito["category_id"],
        "month_start": ambito["month_start"],
        "currency": ambito["currency"],
        "budget_id": presupuesto_id,
    }).mappings().all()
    suma = sum((fila["amount"] for fila in filas if fila["account_id"] is not None), Decimal("0"))
    por_cuenta = ambito["account_id"] is not None
    if por_cuenta:
        general = next((fila["amount"] for fila in filas if fila["account_id"] is None), None)
        suma += importe
    else:
        general = importe
    if general is None or suma <= general:
        return

    moneda = "S/" if ambito["currency"] == "PEN" else "US$"
    mensaje = (f"En {nombre_categoria}, los límites por cuenta sumarían {moneda} {suma:.2f} "
               f"y el límite general sería de {moneda} {general:.2f}. ")
    if por_cuenta:
        mensaje += "Reduce el límite de esta cuenta o aumenta el presupuesto general."
    else:
        mensaje += "Ajusta primero los presupuestos por cuenta o indica un límite general mayor."
    raise HTTPException(422, detail={"code": "LIMITE_PRESUPUESTARIO_INCOHERENTE", "mensaje": mensaje})


# Lista los presupuestos del usuario con los nombres de categoría y cuenta.
@router.get("/presupuestos", response_model=list[BudgetResponse])
def list_budgets(user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            filas = connection.execute(text("""
                SELECT b.id, b.category_id, c.name AS category_name,
                       b.account_id, a.name AS account_name,
                       b.month_start, b.currency, b.amount, b.status
                FROM qori.budgets b
                LEFT JOIN qori.categories c ON c.id = b.category_id
                     AND (c.is_system OR c.user_id = b.user_id)
                LEFT JOIN qori.accounts a ON a.id = b.account_id AND a.user_id = b.user_id
                WHERE b.user_id = :user_id
                ORDER BY b.deactivated_at DESC NULLS FIRST, b.month_start DESC, b.currency, c.name, b.id
            """), {"user_id": user_id}).mappings().all()
            return [BudgetResponse(**fila) for fila in filas]
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudieron consultar los presupuestos.") from error


class BudgetExecutionResponse(BaseModel):
    limite: Decimal
    ejecutado: Decimal
    restante: Decimal
    porcentaje: Decimal
    moneda: Literal["PEN", "USD"]


# "HU 23 aquí empieza"
# Consulta el límite y ejecución del presupuesto y calcula su resumen.
@router.get("/presupuestos/{budget_id}/ejecucion", response_model=BudgetExecutionResponse)
def budget_execution(budget_id: UUID, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            ejecucion = consultar_ejecucion(connection, user_id, budget_id)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo consultar la ejecución del presupuesto.") from error

    if ejecucion is None:
        raise HTTPException(404, "No se encontró el presupuesto.")
    return BudgetExecutionResponse(**ejecucion)


# "HU 21 aquí empieza"
# Crea un presupuesto tras validar categoría, cuenta y coherencia de sus límites.
@router.post("/presupuestos", status_code=201, response_model=BudgetResponse)
def create_budget(budget: CreateBudgetRequest, user_id: UUID = Depends(require_user_id)):
    params = {**budget.model_dump(exclude={"general"}), "user_id": user_id}
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            bloquear_ambito(connection, user_id, budget.category_id, budget.month_start, budget.currency)
            categoria = None
            if not budget.general:
                categoria = connection.execute(text("""
                    SELECT name FROM qori.categories
                    WHERE id = :category_id AND type = 'EXPENSE' AND status = 'ACTIVE'
                      AND (is_system OR user_id = :user_id)
                    FOR SHARE
                """), params).scalar_one_or_none()
                if categoria is None:
                    raise HTTPException(422, "Selecciona una categoría de gasto activa.")

            cuenta = None
            if budget.account_id is not None:
                cuenta = connection.execute(text("""
                    SELECT name, currency FROM qori.accounts
                    WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
                    FOR SHARE
                """), params).mappings().one_or_none()
                if cuenta is None:
                    raise HTTPException(422, "Selecciona una cuenta activa de tu propiedad.")
                if cuenta["currency"] != budget.currency:
                    raise HTTPException(422, "La moneda debe coincidir con la de la cuenta.")

            # El esquema exige un umbral. HU21 solo guarda el presupuesto.
            fila = connection.execute(text("""
                INSERT INTO qori.budgets
                    (user_id, category_id, account_id, month_start, currency, amount, alert_threshold_percent)
                SELECT user_id, :category_id, :account_id, :month_start, :currency, :amount, 100
                FROM qori.profiles WHERE user_id = :user_id
                RETURNING id, category_id, account_id, month_start, currency, amount, status
            """), params).mappings().one_or_none()
            if fila is None:
                raise HTTPException(403, "Se requiere un perfil para crear presupuestos.")
            validar_limite(connection, user_id, params, fila["id"], budget.amount, categoria)
            return BudgetResponse(category_name=categoria, account_name=cuenta["name"] if cuenta else None, **fila)
    except IntegrityError as error:
        indice = getattr(getattr(error.orig, "diag", None), "constraint_name", None)
        if indice in BUDGET_UNIQUE_INDEXES:
            raise HTTPException(409, "Ya existe un presupuesto activo para ese ámbito, categoría, mes y moneda.") from error
        raise HTTPException(503, "No se pudo guardar el presupuesto. Intenta nuevamente.") from error
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo guardar el presupuesto. Intenta nuevamente.") from error


# Actualiza el límite si la versión enviada coincide con el importe actual.
@router.patch("/presupuestos/{budget_id}", status_code=204)
def update_budget(budget_id: UUID, budget: UpdateBudgetRequest, user_id: UUID = Depends(require_user_id)):
    params = {"budget_id": budget_id, "user_id": user_id}
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            ambito, fila = bloquear_presupuesto(connection, params)
            if fila["status"] != "ACTIVE":
                raise HTTPException(409, "El presupuesto está desactivado.")
            mismo_importe = fila["amount"] == budget.amount
            if not mismo_importe and fila["amount"] != budget.previous_amount:
                raise HTTPException(409, "El límite cambió. Consulta el presupuesto antes de editarlo.")
            validar_limite(
                connection, user_id, ambito, budget_id, budget.amount, ambito["category_name"] or "la categoría"
            )
            if mismo_importe:
                return
            connection.execute(text("""
                UPDATE qori.budgets SET amount = :amount
                WHERE id = :budget_id AND user_id = :user_id
            """), {**params, "amount": budget.amount})
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo actualizar el presupuesto. Intenta nuevamente.") from error


# Desactiva un presupuesto sin eliminar su historial.
@router.patch("/presupuestos/{budget_id}/desactivar", status_code=204)
def deactivate_budget(budget_id: UUID, user_id: UUID = Depends(require_user_id)):
    params = {"budget_id": budget_id, "user_id": user_id}
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            _, fila = bloquear_presupuesto(connection, params)
            if fila["status"] == "INACTIVE":
                return
            connection.execute(text("""
                UPDATE qori.budgets
                SET status = 'INACTIVE', deactivated_at = CURRENT_TIMESTAMP
                WHERE id = :budget_id AND user_id = :user_id
            """), params)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo desactivar el presupuesto. Intenta nuevamente.") from error


# Restaura un presupuesto y valida que no duplique otro límite activo.
@router.patch("/presupuestos/{budget_id}/restaurar", status_code=204)
def restore_budget(budget_id: UUID, user_id: UUID = Depends(require_user_id)):
    params = {"budget_id": budget_id, "user_id": user_id}
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            ambito, fila = bloquear_presupuesto(connection, params)
            if fila["status"] == "ACTIVE":
                return
            # El índice parcial arbitra duplicados al volver al estado activo.
            connection.execute(text("""
                UPDATE qori.budgets
                SET status = 'ACTIVE', deactivated_at = NULL
                WHERE id = :budget_id AND user_id = :user_id
            """), params)
            validar_limite(
                connection, user_id, ambito, budget_id, fila["amount"], ambito["category_name"] or "la categoría"
            )
    except IntegrityError as error:
        indice = getattr(getattr(error.orig, "diag", None), "constraint_name", None)
        if indice in BUDGET_UNIQUE_INDEXES:
            raise HTTPException(409, "Ya existe otro presupuesto activo para ese ámbito, categoría, mes y moneda.") from error
        raise HTTPException(503, "No se pudo restaurar el presupuesto. Intenta nuevamente.") from error
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo restaurar el presupuesto. Intenta nuevamente.") from error
