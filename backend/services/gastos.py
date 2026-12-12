from datetime import date, datetime
from decimal import Decimal
from hashlib import sha256
from uuid import UUID
from zoneinfo import ZoneInfo

from sqlalchemy import text
from sqlalchemy.engine import Engine
from sqlalchemy.exc import SQLAlchemyError

from services.errores import MovimientoRechazado
from services.saldos import AVAILABLE_BALANCE_SQL


# "HU 9 aquí empieza"
# Registra un gasto confirmado validando idempotencia, cuenta, categoría y saldo.
def registrar_gasto(
    engine: Engine, user_id: UUID, account_id: UUID, category_id: UUID,
    occurred_on: date, amount: Decimal, request_id: UUID,
) -> UUID:
    today = datetime.now(ZoneInfo("America/Lima")).date()
    if occurred_on > today:
        raise MovimientoRechazado(422, "La fecha del gasto no puede estar en el futuro.")

    payload = f"EXPENSE|{account_id}|{category_id}|{occurred_on}|{amount:.2f}"
    params = {"account_id": account_id, "category_id": category_id, "occurred_on": occurred_on, "amount": amount}
    params.update(user_id=user_id, key=str(request_id), hash=sha256(payload.encode()).hexdigest())

    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            # Bloqueo por request_id: dos envíos iguales al mismo tiempo no crean dos gastos.
            connection.execute(text("""
                SELECT pg_advisory_xact_lock(hashtextextended(CAST(:key AS text), 0))
            """), {"key": f"{user_id}:{request_id}"})
            existing = connection.execute(text("""
                SELECT id, request_hash FROM qori.transactions
                WHERE user_id = :user_id AND idempotency_key = :key
            """), params).mappings().one_or_none()
            if existing:
                if existing["request_hash"] != params["hash"]:
                    raise MovimientoRechazado(409, "La confirmación ya se usó con otros datos.")
                return existing["id"]

            # La cuenta debe pertenecer al usuario del token y estar activa (HU04).
            account = connection.execute(text("""
                SELECT opening_on FROM qori.accounts
                WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
                FOR UPDATE
            """), params).scalar_one_or_none()
            if account is None:
                raise MovimientoRechazado(404, "Cuenta activa no disponible.")
            if occurred_on < account:
                raise MovimientoRechazado(422, "El gasto no puede ser anterior a la apertura de la cuenta.")

            # Solo categorías de gasto: del sistema o creadas por el mismo usuario.
            category = connection.execute(text("""
                SELECT id FROM qori.categories
                WHERE id = :category_id AND status = 'ACTIVE' AND type = 'EXPENSE'
                  AND (is_system OR user_id = :user_id)
                FOR SHARE
            """), params).scalar_one_or_none()
            if category is None:
                raise MovimientoRechazado(422, "Selecciona una categoría de gasto válida.")

            # La cuenta ya está bloqueada. Esta nueva consulta ve el saldo tras la espera.
            available_balance = connection.execute(text(AVAILABLE_BALANCE_SQL), {"account_id": account_id, "user_id": user_id}).scalar_one()
            if amount > available_balance:
                raise MovimientoRechazado(422, {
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
            return expense_id
    except SQLAlchemyError as error:
        raise MovimientoRechazado(503, "No se pudo registrar el gasto. Intenta nuevamente.") from error
