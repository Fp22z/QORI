from datetime import date, datetime
from decimal import Decimal
from hashlib import sha256
from uuid import UUID
from zoneinfo import ZoneInfo

from sqlalchemy import text
from sqlalchemy.engine import Engine
from sqlalchemy.exc import SQLAlchemyError

from services.errores import MovimientoRechazado


# "HU 8 aquí empieza"
# Registra un ingreso confirmado con validación de titular, fecha y categoría.
def registrar_ingreso(
    engine: Engine, user_id: UUID, account_id: UUID, category_id: UUID,
    occurred_on: date, amount: Decimal, request_id: UUID,
) -> UUID:
    today = datetime.now(ZoneInfo("America/Lima")).date()
    if occurred_on > today:
        raise MovimientoRechazado(422, "La fecha del ingreso no puede estar en el futuro.")

    payload = f"{account_id}|{category_id}|{occurred_on}|{amount:.2f}"
    params = {"account_id": account_id, "category_id": category_id, "occurred_on": occurred_on, "amount": amount}
    params.update(user_id=user_id, key=str(request_id), hash=sha256(payload.encode()).hexdigest())

    try:
        with engine.begin() as connection:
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

            account = connection.execute(text("""
                SELECT opening_on FROM qori.accounts
                WHERE id = :account_id AND user_id = :user_id AND status = 'ACTIVE'
                FOR UPDATE
            """), params).scalar_one_or_none()
            if account is None:
                raise MovimientoRechazado(404, "Cuenta activa no disponible.")
            if occurred_on < account:
                raise MovimientoRechazado(422, "El ingreso no puede ser anterior a la apertura de la cuenta.")

            category = connection.execute(text("""
                SELECT id FROM qori.categories
                WHERE id = :category_id AND status = 'ACTIVE' AND type = 'INCOME'
                  AND (is_system OR user_id = :user_id)
                FOR SHARE
            """), params).scalar_one_or_none()
            if category is None:
                raise MovimientoRechazado(422, "Selecciona una categoría de ingreso válida.")

            income_id = connection.execute(text("""
                INSERT INTO qori.transactions
                    (user_id, account_id, category_id, type, amount, occurred_on,
                     status, source, confirmed_at, idempotency_key, request_hash)
                VALUES (:user_id, :account_id, :category_id, 'INCOME', :amount, :occurred_on,
                        'CONFIRMED', 'MANUAL', CURRENT_TIMESTAMP, :key, :hash)
                RETURNING id
            """), params).scalar_one()
            return income_id
    except SQLAlchemyError as error:
        raise MovimientoRechazado(503, "No se pudo registrar el ingreso. Intenta nuevamente.") from error
