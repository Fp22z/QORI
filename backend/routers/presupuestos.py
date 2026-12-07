from datetime import date
from decimal import Decimal
from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, ConfigDict, Field, field_validator
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError, SQLAlchemyError

from database import engine
from routers.session import require_user_id

router = APIRouter()


class CreateBudgetRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    category_id: UUID
    account_id: UUID | None = None
    month_start: date
    currency: Literal["PEN", "USD"]
    amount: Decimal = Field(gt=0, max_digits=19, decimal_places=2)

    @field_validator("month_start")
    @classmethod
    def validate_month_start(cls, value: date) -> date:
        if value.day != 1:
            raise ValueError("El periodo debe empezar el primer día del mes.")
        return value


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
                ORDER BY b.month_start DESC, b.currency, c.name, b.id
            """), {"user_id": user_id}).mappings().all()
            return [BudgetResponse(**fila) for fila in filas]
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudieron consultar los presupuestos.") from error


@router.post("/presupuestos", status_code=201, response_model=BudgetResponse)
def create_budget(budget: CreateBudgetRequest, user_id: UUID = Depends(require_user_id)):
    params = {**budget.model_dump(), "user_id": user_id}
    try:
        with engine.begin() as connection:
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
            return BudgetResponse(category_name=categoria, account_name=cuenta["name"] if cuenta else None, **fila)
    except IntegrityError as error:
        indice = getattr(getattr(error.orig, "diag", None), "constraint_name", None)
        if indice in {"budgets_category_all_accounts", "budgets_category_by_account"}:
            raise HTTPException(409, "Ya existe un presupuesto para ese ámbito, categoría, mes y moneda.") from error
        raise HTTPException(503, "No se pudo guardar el presupuesto. Intenta nuevamente.") from error
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo guardar el presupuesto. Intenta nuevamente.") from error
