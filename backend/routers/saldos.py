# HU10 - Consultar saldos
# Saldo registrado (IND07) = saldo inicial + ingresos - gastos + transferencias recibidas
#                            - transferencias enviadas, contando solo movimientos CONFIRMED.
# Saldo disponible (IND08) = saldo registrado - montos reservados en metas.
# Los totales se calculan por moneda: nunca se suman soles con dólares.

from datetime import date
from decimal import Decimal
from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from database import engine
from routers.session import require_user_id
from services.saldos import SALDO_REGISTRADO_SQL, SALDO_RESERVADO_SQL

router = APIRouter()


class AccountBalance(BaseModel):
    id: UUID
    name: str
    type: str
    currency: str
    opening_balance: Decimal
    registered_balance: Decimal
    reserved_balance: Decimal
    available_balance: Decimal


class CurrencyTotal(BaseModel):
    currency: str
    registered_balance: Decimal
    reserved_balance: Decimal
    available_balance: Decimal


class BalancesResponse(BaseModel):
    accounts: list[AccountBalance]
    totals: list[CurrencyTotal]


BALANCE_SQL = f"""
    SELECT a.id, a.name, a.type, a.currency, a.opening_balance,
           ({SALDO_REGISTRADO_SQL}) AS registered_balance,
           ({SALDO_RESERVADO_SQL}) AS reserved_balance
    FROM qori.accounts a
    WHERE a.user_id = :user_id AND a.status = 'ACTIVE'
"""


# Construye el saldo disponible restando las reservas del saldo registrado.
def to_balance(row) -> AccountBalance:
    return AccountBalance(**row, available_balance=row["registered_balance"] - row["reserved_balance"])


# Lista saldos por cuenta y calcula totales separados por moneda.
@router.get("/saldos", response_model=BalancesResponse)
def list_balances(user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            rows = connection.execute(text(BALANCE_SQL + " ORDER BY a.currency, a.name, a.id"),
                                      {"user_id": user_id}).mappings().all()
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudieron consultar los saldos.") from error

    accounts = [to_balance(row) for row in rows]
    totals = {}
    for account in accounts:
        total = totals.setdefault(account.currency, CurrencyTotal(
            currency=account.currency, registered_balance=0, reserved_balance=0, available_balance=0))
        total.registered_balance += account.registered_balance
        total.reserved_balance += account.reserved_balance
        total.available_balance += account.available_balance
    return BalancesResponse(accounts=accounts, totals=list(totals.values()))


# Devuelve el saldo de una cuenta propia o un 404 si no está disponible.
@router.get("/saldos/{account_id}", response_model=AccountBalance)
def account_balance(account_id: UUID, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            row = connection.execute(text(BALANCE_SQL + " AND a.id = :account_id"),
                                     {"user_id": user_id, "account_id": account_id}).mappings().one_or_none()
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo consultar el saldo.") from error
    # Si la cuenta no existe o es de otro usuario, la respuesta es la misma (HU04).
    if row is None:
        raise HTTPException(404, "Cuenta no encontrada.")
    return to_balance(row)



class PeriodCurrencyIndicators(BaseModel):
    moneda: Literal["PEN", "USD"]
    ingresos: Decimal
    gastos: Decimal
    balance: Decimal
    movimientos: int


class PeriodIndicatorsResponse(BaseModel):
    desde: date
    hasta: date
    indicadores: list[PeriodCurrencyIndicators]


# Calcula ingresos, gastos, balance y cantidad de movimientos del periodo.
@router.get("/indicadores", response_model=PeriodIndicatorsResponse)
def period_indicators(desde: date, hasta: date, user_id: UUID = Depends(require_user_id)):
    if desde > hasta:
        raise HTTPException(422, "La fecha inicial debe ser anterior o igual a la fecha final.")

    try:
        with engine.connect() as connection:
            filas = connection.execute(text("""
                WITH por_moneda AS (
                    SELECT a.currency AS moneda,
                           COALESCE(SUM(CASE WHEN t.type = 'INCOME' THEN t.amount END), 0) AS ingresos,
                           COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' THEN t.amount END), 0) AS gastos,
                           COUNT(t.id) AS movimientos
                    FROM qori.accounts a
                    LEFT JOIN qori.transactions t
                        ON t.account_id = a.id AND t.user_id = a.user_id
                       AND t.status = 'CONFIRMED' AND t.occurred_on BETWEEN :desde AND :hasta
                    WHERE a.user_id = :user_id
                    GROUP BY a.currency
                )
                SELECT moneda, ingresos, gastos, ingresos - gastos AS balance, movimientos
                FROM por_moneda
                ORDER BY moneda
            """), {"user_id": user_id, "desde": desde, "hasta": hasta}).mappings().all()
            return PeriodIndicatorsResponse(
                desde=desde, hasta=hasta, indicadores=[PeriodCurrencyIndicators(**fila) for fila in filas],
            )
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudieron consultar los indicadores. Intenta nuevamente.") from error
