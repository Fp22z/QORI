from datetime import date
from decimal import Decimal
from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, Depends, Header, HTTPException
from pydantic import BaseModel, ConfigDict, Field, StringConstraints, field_validator
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError, SQLAlchemyError
from starlette.concurrency import run_in_threadpool

from database import engine
from routers.auth import obtener_usuario
from routers.session import require_user_id

router = APIRouter()


class CreateAccountRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1, max_length=120)
    type: Literal["CASH", "BANK", "DIGITAL_WALLET"]
    currency: Literal["PEN", "USD"]
    opening_balance: Decimal = Field(ge=0, max_digits=19, decimal_places=2)

    opening_on: date | None = None

    @field_validator("name", mode="before")
    @classmethod
    def trim_name(cls, value):
        return value.strip() if isinstance(value, str) else value


class CreateAccountResponse(BaseModel):
    id: UUID


def insert_account(account: CreateAccountRequest, user_id: UUID) -> UUID:
    values = account.model_dump()
    values["user_id"] = user_id

    try:
        with engine.begin() as connection:
            account_id = connection.execute(
                text("""
                    INSERT INTO qori.accounts
                        (user_id, name, type, currency, opening_balance, opening_on)
                    SELECT user_id, :name, :type, :currency, :opening_balance,
                           COALESCE(CAST(:opening_on AS date),
                                    (CURRENT_TIMESTAMP AT TIME ZONE 'America/Lima')::date)
                    FROM qori.profiles
                    WHERE user_id = :user_id
                    RETURNING id
                """),
                values,
            ).scalar_one_or_none()
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo guardar la cuenta. Intenta nuevamente.") from error

    if account_id is None:
        raise HTTPException(403, "Se requiere un perfil para crear cuentas.")
    return account_id


@router.post("/cuentas", status_code=201, response_model=CreateAccountResponse)
async def create_account(
    account: CreateAccountRequest,
    authorization: str | None = Header(default=None),
):
    if not authorization:
        raise HTTPException(401, "Se requiere una sesión válida.")

    user = await obtener_usuario(authorization)
    account_id = await run_in_threadpool(insert_account, account, UUID(user["user_id"]))
    return CreateAccountResponse(id=account_id)


class AccountResponse(BaseModel):
    id: UUID
    name: str
    currency: str
    opening_on: date
    available_balance: Decimal
    reserved_balance: Decimal


@router.get("/cuentas", response_model=list[AccountResponse])
def list_accounts(user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            rows = connection.execute(text("""
                SELECT a.id, a.name, a.currency, a.opening_on,
                       a.opening_balance + COALESCE(m.net, 0) + COALESCE(t.net, 0)
                           - COALESCE(r.reserved, 0) AS available_balance,
                       COALESCE(r.reserved, 0) AS reserved_balance
                FROM qori.accounts a
                LEFT JOIN LATERAL (
                    SELECT SUM(CASE WHEN type = 'INCOME' THEN amount ELSE -amount END) AS net
                    FROM qori.transactions
                    WHERE user_id = a.user_id AND account_id = a.id AND status = 'CONFIRMED'
                ) m ON TRUE
                LEFT JOIN LATERAL (
                    SELECT SUM(CASE WHEN to_account_id = a.id THEN amount ELSE -amount END) AS net
                    FROM qori.internal_transfers
                    WHERE user_id = a.user_id AND status = 'CONFIRMED'
                      AND (from_account_id = a.id OR to_account_id = a.id)
                ) t ON TRUE
                LEFT JOIN LATERAL (
                    SELECT SUM(amount) AS reserved FROM qori.goal_reservations
                    WHERE account_id = a.id AND status = 'ACTIVE'
                ) r ON TRUE
                WHERE a.user_id = :user_id AND a.status = 'ACTIVE'
                ORDER BY a.name, a.id
            """), {"user_id": user_id}).mappings()
            return [AccountResponse(**row) for row in rows]
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudieron consultar las cuentas.") from error


class UpdateAccountRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=120)]
    type: Literal["CASH", "BANK", "DIGITAL_WALLET"]


class AccountEditResponse(BaseModel):
    id: UUID
    name: str
    type: Literal["CASH", "BANK", "DIGITAL_WALLET"]
    currency: Literal["PEN", "USD"]
    opening_on: date


@router.get("/cuentas/{account_id}", response_model=AccountEditResponse)
def get_account_for_edit(account_id: UUID, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            row = connection.execute(text("""
                SELECT id, name, type, currency, opening_on
                FROM qori.accounts
                WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
            """), {"account_id": account_id, "user_id": user_id}).mappings().one_or_none()
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo consultar la cuenta. Intenta nuevamente.") from error

    if row is None:
        raise HTTPException(404, "Cuenta activa no encontrada.")
    return AccountEditResponse(**row)


@router.patch("/cuentas/{account_id}", response_model=AccountEditResponse)
def update_account(
    account_id: UUID,
    account: UpdateAccountRequest,
    user_id: UUID = Depends(require_user_id),
):
    params = {"account_id": account_id, "user_id": user_id, "name": account.name, "type": account.type}

    try:
        with engine.begin() as connection:
            row = connection.execute(text("""
                UPDATE qori.accounts
                SET name = :name, type = :type
                WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
                RETURNING id, name, type, currency, opening_on
            """), params).mappings().one_or_none()
    except IntegrityError as error:
        if getattr(getattr(error.orig, "diag", None), "constraint_name", None) == "accounts_active_name":
            raise HTTPException(409, "Ya tienes una cuenta activa con ese nombre y moneda.") from error
        raise HTTPException(503, "No se pudo actualizar la cuenta. Intenta nuevamente.") from error
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo actualizar la cuenta. Intenta nuevamente.") from error

    if row is None:
        raise HTTPException(404, "Cuenta activa no encontrada.")
    return AccountEditResponse(**row)


@router.patch("/cuentas/{account_id}/desactivar", status_code=204)
def archive_account(account_id: UUID, user_id: UUID = Depends(require_user_id)):
    params = {"account_id": account_id, "user_id": user_id}
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            estado = connection.execute(text("""
                SELECT status FROM qori.accounts
                WHERE id = :account_id AND user_id = :user_id
                FOR UPDATE
            """), params).scalar_one_or_none()

            if estado is None:
                raise HTTPException(404, "Cuenta no encontrada.")
            if estado == "ARCHIVED":
                return

            # Después de tomar el bloqueo se leen los movimientos ya confirmados.
            # El saldo registrado usa la misma fórmula que /saldos, antes de restar reservas.
            datos = connection.execute(text("""
                SELECT a.opening_balance + COALESCE((
                    SELECT SUM(CASE WHEN t.type = 'INCOME' THEN t.amount ELSE -t.amount END)
                    FROM qori.transactions t
                    WHERE t.user_id = a.user_id AND t.account_id = a.id AND t.status = 'CONFIRMED'
                ), 0) + COALESCE((
                    SELECT SUM(CASE WHEN t.to_account_id = a.id THEN t.amount ELSE -t.amount END)
                    FROM qori.internal_transfers t
                    WHERE t.user_id = a.user_id AND t.status = 'CONFIRMED'
                      AND (t.from_account_id = a.id OR t.to_account_id = a.id)
                ), 0) AS registered_balance,
                EXISTS (
                    SELECT 1 FROM qori.goal_reservations r
                    WHERE r.account_id = a.id AND r.status = 'ACTIVE'
                ) AS has_reservations,
                EXISTS (
                    SELECT 1 FROM qori.transactions t
                    WHERE t.user_id = a.user_id AND t.account_id = a.id AND t.status = 'PENDING'
                ) OR EXISTS (
                    SELECT 1 FROM qori.internal_transfers t
                    WHERE t.user_id = a.user_id AND t.status = 'PENDING'
                      AND (t.from_account_id = a.id OR t.to_account_id = a.id)
                ) AS has_pending
                FROM qori.accounts a
                WHERE a.id = :account_id AND a.user_id = :user_id
            """), params).mappings().one()

            if datos["has_pending"]:
                raise HTTPException(409, {
                    "code": "CUENTA_CON_PENDIENTES",
                    "mensaje": "Resuelve las operaciones pendientes de la cuenta antes de desactivarla.",
                })
            if datos["has_reservations"]:
                raise HTTPException(409, {
                    "code": "CUENTA_CON_RESERVAS",
                    "mensaje": "La cuenta tiene reservas activas.",
                })
            if datos["registered_balance"] != 0:
                raise HTTPException(409, {
                    "code": "CUENTA_CON_SALDO",
                    "mensaje": "El saldo registrado de la cuenta debe ser cero.",
                })

            connection.execute(text("""
                UPDATE qori.accounts
                SET status = 'ARCHIVED', archived_at = CURRENT_TIMESTAMP
                WHERE id = :account_id AND user_id = :user_id
            """), params)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo desactivar la cuenta. Intenta nuevamente.") from error
