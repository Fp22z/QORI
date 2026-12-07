from datetime import date, datetime, timezone
from decimal import Decimal
from hashlib import sha256
from json import dumps
from typing import Literal
from zoneinfo import ZoneInfo
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from database import engine
from routers.session import require_user_id

router = APIRouter()

AVAILABLE_BALANCE_SQL = """
SELECT a.opening_balance
    + COALESCE((
        SELECT SUM(CASE WHEN type = 'INCOME' THEN amount ELSE -amount END)
        FROM qori.transactions
        WHERE user_id = a.user_id AND account_id = a.id AND status = 'CONFIRMED'
    ), 0)
    + COALESCE((
        SELECT SUM(CASE WHEN to_account_id = a.id THEN amount ELSE -amount END)
        FROM qori.internal_transfers
        WHERE user_id = a.user_id AND status = 'CONFIRMED'
          AND (from_account_id = a.id OR to_account_id = a.id)
    ), 0)
    - COALESCE((
        SELECT SUM(amount)
        FROM qori.goal_reservations
        WHERE account_id = a.id AND status = 'ACTIVE'
    ), 0)
FROM qori.accounts a
WHERE a.id = :account_id AND a.user_id = :user_id AND a.status = 'ACTIVE'
"""


class CreateIncomeRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    account_id: UUID
    category_id: UUID
    occurred_on: date
    amount: Decimal = Field(gt=0, max_digits=19, decimal_places=2)
    request_id: UUID


class IncomeResponse(BaseModel):
    id: UUID


@router.post("/movimientos/ingresos", status_code=201, response_model=IncomeResponse)
def create_income(income: CreateIncomeRequest, user_id: UUID = Depends(require_user_id)):
    today = datetime.now(ZoneInfo("America/Lima")).date()
    if income.occurred_on > today:
        raise HTTPException(422, "La fecha del ingreso no puede estar en el futuro.")

    payload = f"{income.account_id}|{income.category_id}|{income.occurred_on}|{income.amount:.2f}"
    params = income.model_dump(exclude={"request_id"})
    params.update(user_id=user_id, key=str(income.request_id), hash=sha256(payload.encode()).hexdigest())

    try:
        with engine.begin() as connection:
            connection.execute(text("""
                SELECT pg_advisory_xact_lock(hashtextextended(CAST(:key AS text), 0))
            """), {"key": f"{user_id}:{income.request_id}"})
            existing = connection.execute(text("""
                SELECT id, request_hash FROM qori.transactions
                WHERE user_id = :user_id AND idempotency_key = :key
            """), params).mappings().one_or_none()
            if existing:
                if existing["request_hash"] != params["hash"]:
                    raise HTTPException(409, "La confirmación ya se usó con otros datos.")
                return IncomeResponse(id=existing["id"])

            account = connection.execute(text("""
                SELECT opening_on FROM qori.accounts
                WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
                FOR UPDATE
            """), params).scalar_one_or_none()
            if account is None:
                raise HTTPException(404, "Cuenta activa no disponible.")
            if income.occurred_on < account:
                raise HTTPException(422, "El ingreso no puede ser anterior a la apertura de la cuenta.")

            category = connection.execute(text("""
                SELECT id FROM qori.categories
                WHERE id = :category_id AND status = 'ACTIVE' AND type = 'INCOME'
                  AND (is_system OR user_id = :user_id)
                FOR SHARE
            """), params).scalar_one_or_none()
            if category is None:
                raise HTTPException(422, "Selecciona una categoría de ingreso válida.")

            income_id = connection.execute(text("""
                INSERT INTO qori.transactions
                    (user_id, account_id, category_id, type, amount, occurred_on,
                     status, source, confirmed_at, idempotency_key, request_hash)
                VALUES (:user_id, :account_id, :category_id, 'INCOME', :amount, :occurred_on,
                        'CONFIRMED', 'MANUAL', CURRENT_TIMESTAMP, :key, :hash)
                RETURNING id
            """), params).scalar_one()
            return IncomeResponse(id=income_id)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo registrar el ingreso. Intenta nuevamente.") from error


# HU09 - Registrar gasto
# Sigue el mismo formato que el ingreso (HU08): la cuenta y la categoría deben ser del usuario
# autenticado, el importe debe ser mayor que 0 y request_id evita guardar el gasto dos veces
# si Android reintenta por mala conexión.

class CreateExpenseRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    account_id: UUID
    category_id: UUID
    occurred_on: date
    amount: Decimal = Field(gt=0, max_digits=19, decimal_places=2)
    request_id: UUID


class ExpenseResponse(BaseModel):
    id: UUID


@router.post("/movimientos/gastos", status_code=201, response_model=ExpenseResponse)
def create_expense(expense: CreateExpenseRequest, user_id: UUID = Depends(require_user_id)):
    today = datetime.now(ZoneInfo("America/Lima")).date()
    if expense.occurred_on > today:
        raise HTTPException(422, "La fecha del gasto no puede estar en el futuro.")

    payload = f"EXPENSE|{expense.account_id}|{expense.category_id}|{expense.occurred_on}|{expense.amount:.2f}"
    params = expense.model_dump(exclude={"request_id"})
    params.update(user_id=user_id, key=str(expense.request_id), hash=sha256(payload.encode()).hexdigest())

    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            # Bloqueo por request_id: dos envíos iguales al mismo tiempo no crean dos gastos.
            connection.execute(text("""
                SELECT pg_advisory_xact_lock(hashtextextended(CAST(:key AS text), 0))
            """), {"key": f"{user_id}:{expense.request_id}"})
            existing = connection.execute(text("""
                SELECT id, request_hash FROM qori.transactions
                WHERE user_id = :user_id AND idempotency_key = :key
            """), params).mappings().one_or_none()
            if existing:
                if existing["request_hash"] != params["hash"]:
                    raise HTTPException(409, "La confirmación ya se usó con otros datos.")
                return ExpenseResponse(id=existing["id"])

            # La cuenta debe pertenecer al usuario del token y estar activa (HU04).
            account = connection.execute(text("""
                SELECT opening_on FROM qori.accounts
                WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
                FOR UPDATE
            """), params).scalar_one_or_none()
            if account is None:
                raise HTTPException(404, "Cuenta activa no disponible.")
            if expense.occurred_on < account:
                raise HTTPException(422, "El gasto no puede ser anterior a la apertura de la cuenta.")

            # Solo categorías de gasto: del sistema o creadas por el mismo usuario.
            category = connection.execute(text("""
                SELECT id FROM qori.categories
                WHERE id = :category_id AND status = 'ACTIVE' AND type = 'EXPENSE'
                  AND (is_system OR user_id = :user_id)
                FOR SHARE
            """), params).scalar_one_or_none()
            if category is None:
                raise HTTPException(422, "Selecciona una categoría de gasto válida.")

            # La cuenta ya está bloqueada. Esta nueva consulta ve el saldo tras la espera.
            available_balance = connection.execute(text(AVAILABLE_BALANCE_SQL), {"account_id": expense.account_id, "user_id": user_id}).scalar_one()
            if expense.amount > available_balance:
                raise HTTPException(422, {
                    "code": "SALDO_INSUFICIENTE",
                    "mensaje": "El gasto supera el saldo disponible.",
                })

            expense_id = connection.execute(text("""
                INSERT INTO qori.transactions
                    (user_id, account_id, category_id, type, amount, occurred_on,
                     status, source, confirmed_at, idempotency_key, request_hash)
                VALUES (:user_id, :account_id, :category_id, 'EXPENSE', :amount, :occurred_on,
                        'CONFIRMED', 'MANUAL', CURRENT_TIMESTAMP, :key, :hash)
                RETURNING id
            """), params).scalar_one()
            return ExpenseResponse(id=expense_id)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo registrar el gasto. Intenta nuevamente.") from error


class ConfirmationResponse(BaseModel):
    resultado: Literal["REGISTRADO", "INDETERMINADO"]
    id: UUID | None = None
    estado: Literal["PENDING", "CONFIRMED", "CANCELLED"] | None = None
    tipo: Literal["INCOME", "EXPENSE"] | None = None


@router.get("/movimientos/confirmaciones/{request_id}", response_model=ConfirmationResponse)
def get_confirmation(request_id: UUID, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            movimiento = connection.execute(text("""
                SELECT id, status AS estado, type AS tipo
                FROM qori.transactions
                WHERE user_id = :user_id AND idempotency_key = :key
            """), {"user_id": user_id, "key": str(request_id)}).mappings().one_or_none()
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo consultar la confirmación. Intenta nuevamente.") from error

    if movimiento is None:
        return ConfirmationResponse(resultado="INDETERMINADO")

    return ConfirmationResponse(resultado="REGISTRADO", **movimiento)


class HistoryAccount(BaseModel):
    id: UUID
    name: str
    currency: Literal["PEN", "USD"]


class HistoryMovement(BaseModel):
    id: UUID
    type: Literal["INCOME", "EXPENSE", "TRANSFER"]
    occurred_on: date
    amount: Decimal
    account: HistoryAccount
    category: str | None
    description: str | None
    status: Literal["CONFIRMED", "CANCELLED"]
    can_manage: bool
    to_account: HistoryAccount | None = None


class HistoryCursor(BaseModel):
    occurred_on: date
    id: UUID


class HistoryResponse(BaseModel):
    items: list[HistoryMovement]
    next_cursor: HistoryCursor | None
    accounts: list[HistoryAccount] | None


def history_accounts(connection, user_id: UUID) -> list[HistoryAccount]:
    rows = connection.execute(text("""
        SELECT id, name, currency FROM qori.accounts
        WHERE user_id = :user_id
        ORDER BY name, currency, id
    """), {"user_id": user_id}).mappings()
    return [HistoryAccount(**row) for row in rows]


@router.get("/movimientos", response_model=HistoryResponse)
def list_movements(
    user_id: UUID = Depends(require_user_id),
    tipo: Literal["INCOME", "EXPENSE"] | None = None,
    cuenta_id: UUID | None = None,
    desde: date | None = None,
    hasta: date | None = None,
    antes_fecha: date | None = None,
    antes_id: UUID | None = None,
    limite: int = Query(default=20, ge=1, le=100),
    incluir_cuentas: bool = False,
):
    if desde is not None and hasta is not None and desde > hasta:
        raise HTTPException(422, "La fecha inicial debe ser anterior o igual a la fecha final.")
    if (antes_fecha is None) != (antes_id is None):
        raise HTTPException(422, "La página requiere la fecha y el identificador del último movimiento.")

    filtros = ["t.user_id = :user_id", "t.status IN ('CONFIRMED', 'CANCELLED')"]
    parametros = {"user_id": user_id, "cantidad": limite + 1}
    for nombre, valor, condicion in (
        ("tipo", tipo, "t.type = :tipo"),
        ("cuenta_id", cuenta_id, "t.account_id = :cuenta_id"),
        ("desde", desde, "t.occurred_on >= :desde"),
        ("hasta", hasta, "t.occurred_on <= :hasta"),
    ):
        if valor is not None:
            filtros.append(condicion)
            parametros[nombre] = valor
    if antes_fecha is not None:
        filtros.append("(t.occurred_on, t.id) < (:antes_fecha, :antes_id)")
        parametros.update(antes_fecha=antes_fecha, antes_id=antes_id)

    # Solo se interpolan fragmentos SQL constantes. Los valores se pasan como parámetros.
    condiciones = " AND ".join(filtros)
    try:
        with engine.connect() as connection:
            rows = connection.execute(text(f"""
                SELECT t.id, t.type, t.occurred_on, t.amount, t.description,
                       a.id AS account_id, a.name AS account_name, a.currency,
                       c.name AS category, t.status,
                       (t.status = 'CONFIRMED' AND t.source = 'MANUAL' AND a.status = 'ACTIVE') AS can_manage
                FROM qori.transactions t
                JOIN qori.accounts a ON a.id = t.account_id AND a.user_id = t.user_id
                LEFT JOIN qori.categories c ON c.id = t.category_id AND c.type = t.type
                     AND (c.is_system OR c.user_id = t.user_id)
                WHERE {condiciones}
                ORDER BY t.occurred_on DESC, t.id DESC
                LIMIT :cantidad
            """), parametros).mappings().all()

            cuentas = history_accounts(connection, user_id) if incluir_cuentas else None
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo consultar el historial. Intenta nuevamente.") from error

    items = [
        HistoryMovement(
            id=row["id"], type=row["type"], occurred_on=row["occurred_on"],
            amount=row["amount"], description=row["description"], category=row["category"],
            status=row["status"], can_manage=row["can_manage"],
            account=HistoryAccount(id=row["account_id"], name=row["account_name"], currency=row["currency"]),
        )
        for row in rows[:limite]
    ]
    siguiente = None
    if len(rows) > limite:
        ultimo = items[-1]
        siguiente = HistoryCursor(occurred_on=ultimo.occurred_on, id=ultimo.id)
    return HistoryResponse(items=items, next_cursor=siguiente, accounts=cuentas)



class CorrectMovementRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    revision: str = Field(pattern=r"^[0-9a-f]{64}$")
    category_id: UUID
    occurred_on: date
    amount: Decimal = Field(gt=0, max_digits=19, decimal_places=2)


class MovementCorrectionResponse(BaseModel):
    id: UUID
    type: Literal["INCOME", "EXPENSE"]
    account: HistoryAccount
    opening_on: date
    category_id: UUID
    category: str | None
    occurred_on: date
    amount: Decimal
    revision: str


def movement_revision(row) -> str:
    actualizado = row["updated_at"].astimezone(timezone.utc).isoformat()
    version = f"{actualizado}|{row['amount']:.2f}|{row['occurred_on']}|{row['category_id']}"
    return sha256(version.encode()).hexdigest()


def require_correctable_movement(row):
    if row is None:
        raise HTTPException(404, "Movimiento no encontrado.")
    if row["status"] != "CONFIRMED" or row["source"] != "MANUAL":
        raise HTTPException(409, "Solo se pueden corregir movimientos manuales confirmados.")


@router.get("/movimientos/{movement_id}/correccion", response_model=MovementCorrectionResponse)
def get_movement_for_correction(movement_id: UUID, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            row = connection.execute(text("""
                SELECT t.id, t.type, t.status, t.source, t.amount, t.occurred_on, t.updated_at,
                       t.category_id, c.name AS category, a.id AS account_id, a.name AS account_name,
                       a.currency, a.opening_on, a.status AS account_status
                FROM qori.transactions t
                JOIN qori.accounts a ON a.id = t.account_id AND a.user_id = t.user_id
                LEFT JOIN qori.categories c ON c.id = t.category_id AND c.type = t.type
                    AND (c.is_system OR c.user_id = t.user_id)
                WHERE t.id = :movement_id AND t.user_id = :user_id
            """), {"movement_id": movement_id, "user_id": user_id}).mappings().one_or_none()
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo consultar el movimiento.") from error

    require_correctable_movement(row)
    if row["account_status"] != "ACTIVE":
        raise HTTPException(409, "No se puede corregir un movimiento de una cuenta desactivada.")
    return MovementCorrectionResponse(
        id=row["id"], type=row["type"], occurred_on=row["occurred_on"], amount=row["amount"],
        account=HistoryAccount(id=row["account_id"], name=row["account_name"], currency=row["currency"]),
        opening_on=row["opening_on"], category_id=row["category_id"], category=row["category"],
        revision=movement_revision(row),
    )


@router.patch("/movimientos/{movement_id}/correccion", response_model=IncomeResponse)
def correct_movement(
    movement_id: UUID, correction: CorrectMovementRequest, user_id: UUID = Depends(require_user_id),
):
    identity = {"movement_id": movement_id, "user_id": user_id}
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            row = connection.execute(text("""
                SELECT account_id, category_id, type, status, source, amount, occurred_on, updated_at
                FROM qori.transactions
                WHERE id = :movement_id AND user_id = :user_id
                FOR UPDATE
            """), identity).mappings().one_or_none()
            require_correctable_movement(row)

            cuenta = {"account_id": row["account_id"], "user_id": user_id}
            apertura = connection.execute(text("""
                SELECT opening_on FROM qori.accounts
                WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
                FOR UPDATE
            """), cuenta).scalar_one_or_none()
            if apertura is None:
                raise HTTPException(409, "No se puede corregir un movimiento de una cuenta desactivada.")

            if (correction.amount == row["amount"] and correction.occurred_on == row["occurred_on"]
                    and correction.category_id == row["category_id"]):
                return IncomeResponse(id=movement_id)
            if correction.revision != movement_revision(row):
                raise HTTPException(409, "El movimiento cambió. Vuelve a cargarlo antes de guardar.")

            hoy = datetime.now(ZoneInfo("America/Lima")).date()
            if not apertura <= correction.occurred_on <= hoy:
                raise HTTPException(422, "La fecha debe estar entre la apertura de la cuenta y hoy.")

            categoria = connection.execute(text("""
                SELECT id FROM qori.categories
                WHERE id = :category_id AND status = 'ACTIVE' AND type = :type
                  AND (is_system OR user_id = :user_id)
                FOR SHARE
            """), {"category_id": correction.category_id, "type": row["type"], "user_id": user_id}).scalar_one_or_none()
            if categoria is None:
                raise HTTPException(422, "Selecciona una categoría activa del mismo tipo.")

            diferencia = correction.amount - row["amount"]
            efecto = diferencia if row["type"] == "INCOME" else -diferencia
            # El saldo calculado aún incluye el importe anterior.
            if efecto < 0:
                saldo = connection.execute(text(AVAILABLE_BALANCE_SQL), cuenta).scalar_one()
                if saldo + efecto < 0:
                    raise HTTPException(422, {
                        "code": "SALDO_INSUFICIENTE",
                        "mensaje": "La corrección supera el saldo disponible de la cuenta.",
                    })

            connection.execute(text("""
                UPDATE qori.transactions
                SET amount = :amount, occurred_on = :occurred_on, category_id = :category_id
                WHERE id = :movement_id AND user_id = :user_id
            """), {**identity, **correction.model_dump(exclude={"revision"})})
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo corregir el movimiento. Intenta nuevamente.") from error

    return IncomeResponse(id=movement_id)



@router.patch("/movimientos/{movement_id}/anular", status_code=204)
def cancel_movement(movement_id: UUID, user_id: UUID = Depends(require_user_id)):
    identity = {"movement_id": movement_id, "user_id": user_id}
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            row = connection.execute(text("""
                SELECT account_id, status, source, type, amount
                FROM qori.transactions
                WHERE id = :movement_id AND user_id = :user_id
                FOR UPDATE
            """), identity).mappings().one_or_none()

            if row is None:
                raise HTTPException(404, "Movimiento no encontrado.")
            if row["source"] != "MANUAL" or row["status"] not in ("CONFIRMED", "CANCELLED"):
                raise HTTPException(409, "Solo se pueden anular movimientos manuales confirmados.")
            if row["status"] == "CANCELLED":
                return

            cuenta = {"account_id": row["account_id"], "user_id": user_id}
            activa = connection.execute(text("""
                SELECT id FROM qori.accounts
                WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
                FOR UPDATE
            """), cuenta).scalar_one_or_none()
            if activa is None:
                raise HTTPException(409, "No se puede anular un movimiento de una cuenta desactivada.")

            saldo = connection.execute(text(AVAILABLE_BALANCE_SQL), cuenta).scalar_one()
            efecto = -row["amount"] if row["type"] == "INCOME" else row["amount"]
            if saldo + efecto < 0:
                raise HTTPException(422, {
                    "code": "SALDO_INSUFICIENTE",
                    "mensaje": "La anulación dejaría el saldo disponible por debajo de cero.",
                })

            # El saldo solo suma filas CONFIRMED. Mantener la fila evita otra reversión en un reintento.
            connection.execute(text("""
                UPDATE qori.transactions
                SET status = 'CANCELLED', cancelled_at = CURRENT_TIMESTAMP
                WHERE id = :movement_id AND user_id = :user_id
            """), identity)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo anular el movimiento. Intenta nuevamente.") from error



class CreateTransferRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    from_account_id: UUID
    to_account_id: UUID
    amount: Decimal = Field(gt=0, max_digits=19, decimal_places=2)
    description: str | None = Field(None, max_length=250)
    request_id: UUID


class TransferConfirmation(BaseModel):
    resultado: Literal["REGISTRADO", "INDETERMINADO"]
    id: UUID | None = None
    estado: Literal["PENDING", "CONFIRMED", "CANCELLED"] | None = None


def transfer_rejected(status: int, message: str) -> HTTPException:
    return HTTPException(status, {"code": "TRANSFERENCIA_RECHAZADA", "mensaje": message})


@router.post("/movimientos/transferencias", status_code=201, response_model=IncomeResponse)
def create_transfer(transfer: CreateTransferRequest, user_id: UUID = Depends(require_user_id)):
    origen, destino = transfer.from_account_id, transfer.to_account_id
    description = (transfer.description or "").strip() or None
    payload = dumps([str(origen), str(destino), f"{transfer.amount:.2f}", description])
    params = {
        "user_id": user_id, "key": str(transfer.request_id), "hash": sha256(payload.encode()).hexdigest(),
        "origin": origen, "target": destino, "amount": transfer.amount, "description": description,
    }
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            connection.execute(text("""
                SELECT pg_advisory_xact_lock(hashtextextended(CAST(:lock_key AS text), 0))
            """), {"lock_key": f"transferencia:{user_id}:{transfer.request_id}"})
            existente = connection.execute(text("""
                SELECT id, request_hash FROM qori.internal_transfers
                WHERE user_id = :user_id AND idempotency_key = :key
            """), params).mappings().one_or_none()
            if existente is not None:
                if existente["request_hash"] != params["hash"]:
                    raise HTTPException(409, "El request_id ya se usó con otros datos de transferencia.")
                return IncomeResponse(id=existente["id"])

            if origen == destino:
                raise transfer_rejected(422, "El origen y el destino deben ser cuentas diferentes.")

            cuentas = connection.execute(text("""
                SELECT id, currency, opening_on FROM qori.accounts
                WHERE user_id = :user_id AND status = 'ACTIVE' AND id IN (:origin, :target)
                ORDER BY id
                FOR UPDATE
            """), params).mappings().all()
            if len(cuentas) != 2:
                raise transfer_rejected(404, "Una de las cuentas activas no está disponible.")
            if cuentas[0]["currency"] != cuentas[1]["currency"]:
                raise transfer_rejected(422, "Las cuentas deben tener la misma moneda.")

            hoy = datetime.now(ZoneInfo("America/Lima")).date()
            if any(cuenta["opening_on"] > hoy for cuenta in cuentas):
                raise transfer_rejected(422, "La transferencia no puede ser anterior a la apertura de las cuentas.")
            saldo = connection.execute(text(AVAILABLE_BALANCE_SQL), {
                "account_id": origen, "user_id": user_id,
            }).scalar_one()
            if saldo < transfer.amount:
                raise transfer_rejected(422, "El importe supera el saldo disponible de la cuenta de origen.")

            transfer_id = connection.execute(text("""
                INSERT INTO qori.internal_transfers
                    (user_id, from_account_id, to_account_id, amount, description, occurred_on,
                     status, confirmed_at, idempotency_key, request_hash)
                VALUES (:user_id, :origin, :target, :amount, :description, :occurred_on,
                        'CONFIRMED', CURRENT_TIMESTAMP, :key, :hash)
                RETURNING id
            """), {**params, "occurred_on": hoy}).scalar_one()
            return IncomeResponse(id=transfer_id)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo confirmar la transferencia.") from error


@router.get("/movimientos/transferencias/confirmaciones/{request_id}", response_model=TransferConfirmation)
def get_transfer_confirmation(request_id: UUID, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            fila = connection.execute(text("""
                SELECT id, status FROM qori.internal_transfers
                WHERE user_id = :user_id AND idempotency_key = :key
            """), {"user_id": user_id, "key": str(request_id)}).mappings().one_or_none()
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo consultar la transferencia.") from error
    if fila is None:
        return TransferConfirmation(resultado="INDETERMINADO")
    return TransferConfirmation(resultado="REGISTRADO", id=fila["id"], estado=fila["status"])


@router.get("/movimientos/transferencias", response_model=HistoryResponse)
def list_transfers(
    user_id: UUID = Depends(require_user_id),
    cuenta_id: UUID | None = None,
    desde: date | None = None,
    hasta: date | None = None,
    antes_fecha: date | None = None,
    antes_id: UUID | None = None,
    limite: int = Query(default=20, ge=1, le=100),
    incluir_cuentas: bool = False,
):
    if desde is not None and hasta is not None and desde > hasta:
        raise HTTPException(422, "La fecha inicial debe ser anterior o igual a la fecha final.")
    if (antes_fecha is None) != (antes_id is None):
        raise HTTPException(422, "La página requiere la fecha y el identificador de la última transferencia.")

    filtros = ["t.user_id = :user_id", "t.status IN ('CONFIRMED', 'CANCELLED')"]
    parametros = {"user_id": user_id, "cantidad": limite + 1}
    for nombre, valor, condicion in (
        ("cuenta_id", cuenta_id, "(t.from_account_id = :cuenta_id OR t.to_account_id = :cuenta_id)"),
        ("desde", desde, "t.occurred_on >= :desde"),
        ("hasta", hasta, "t.occurred_on <= :hasta"),
    ):
        if valor is not None:
            filtros.append(condicion)
            parametros[nombre] = valor
    if antes_fecha is not None:
        filtros.append("(t.occurred_on, t.id) < (:antes_fecha, :antes_id)")
        parametros.update(antes_fecha=antes_fecha, antes_id=antes_id)

    condiciones = " AND ".join(filtros)
    try:
        with engine.connect() as connection:
            rows = connection.execute(text(f"""
                SELECT t.id, t.amount, t.occurred_on, t.description, t.status,
                       a.id AS origin_id, a.name AS origin_name, a.currency AS origin_currency,
                       b.id AS target_id, b.name AS target_name, b.currency AS target_currency
                FROM qori.internal_transfers t
                JOIN qori.accounts a ON a.id = t.from_account_id AND a.user_id = t.user_id
                JOIN qori.accounts b ON b.id = t.to_account_id AND b.user_id = t.user_id
                WHERE {condiciones}
                ORDER BY t.occurred_on DESC, t.id DESC LIMIT :cantidad
            """), parametros).mappings().all()
            cuentas = history_accounts(connection, user_id) if incluir_cuentas else None
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo consultar el historial de transferencias.") from error

    items = [
        HistoryMovement(
            id=r["id"], type="TRANSFER", occurred_on=r["occurred_on"], amount=r["amount"],
            account=HistoryAccount(id=r["origin_id"], name=r["origin_name"], currency=r["origin_currency"]),
            to_account=HistoryAccount(id=r["target_id"], name=r["target_name"], currency=r["target_currency"]),
            category=None, description=r["description"], status=r["status"], can_manage=False,
        )
        for r in rows[:limite]
    ]
    siguiente = HistoryCursor(occurred_on=items[-1].occurred_on, id=items[-1].id) if len(rows) > limite else None
    return HistoryResponse(items=items, next_cursor=siguiente, accounts=cuentas)
