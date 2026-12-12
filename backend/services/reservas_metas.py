from datetime import datetime
from hashlib import sha256
from zoneinfo import ZoneInfo

from sqlalchemy import text

from services.errores import MovimientoRechazado
from services.saldos import AVAILABLE_BALANCE_SQL


# "HU 25 aquí empieza"
# Reserva saldo disponible en una meta activa con control de moneda e idempotencia.
def reservar_para_meta(conexion, user_id, meta_id, datos):
    huella = sha256(f"{meta_id}|{datos.amount:.2f}".encode()).hexdigest()
    params = {
        "user_id": user_id, "meta_id": meta_id, "account_id": datos.account_id,
        "amount": datos.amount, "key": str(datos.request_id), "hash": huella,
    }

    # Gastos, transferencias y reservas comparten el bloqueo de la cuenta.
    cuenta = conexion.execute(text("""
        SELECT currency, status, opening_on FROM qori.accounts
        WHERE id = :account_id AND user_id = :user_id
        FOR UPDATE
    """), params).mappings().one_or_none()
    if cuenta is None:
        rechazar_reserva(404, "CUENTA_NO_DISPONIBLE")

    repetida = conexion.execute(text("""
        SELECT r.id, r.goal_id, r.account_id, r.amount, r.request_hash
        FROM qori.goal_reservations r
        JOIN qori.goals g ON g.id = r.goal_id AND g.user_id = :user_id
        WHERE r.account_id = :account_id AND r.idempotency_key = :key
    """), params).mappings().one_or_none()
    if repetida is not None:
        if repetida["request_hash"] != huella:
            rechazar_reserva(409, "RESERVA_REFERENCIA_USADA")
        return repetida

    if cuenta["status"] != "ACTIVE":
        rechazar_reserva(404, "CUENTA_NO_DISPONIBLE")
    meta = conexion.execute(text("""
        SELECT currency, status FROM qori.goals
        WHERE id = :meta_id AND user_id = :user_id
        FOR SHARE
    """), params).mappings().one_or_none()
    if meta is None or meta["status"] != "ACTIVE":
        rechazar_reserva(404, "META_NO_DISPONIBLE")
    if cuenta["currency"] != meta["currency"]:
        rechazar_reserva(422, "MONEDAS_DISTINTAS")

    hoy = datetime.now(ZoneInfo("America/Lima")).date()
    if cuenta["opening_on"] > hoy:
        rechazar_reserva(422, "RESERVA_FECHA_INVALIDA")

    saldo = conexion.execute(text(AVAILABLE_BALANCE_SQL), {
        "account_id": datos.account_id, "user_id": user_id,
    }).scalar_one()
    if datos.amount > saldo:
        rechazar_reserva(422, "SALDO_INSUFICIENTE")

    return conexion.execute(text("""
        INSERT INTO qori.goal_reservations
            (goal_id, account_id, amount, reserved_on, idempotency_key, request_hash)
        VALUES (:meta_id, :account_id, :amount, :hoy, :key, :hash)
        RETURNING id, goal_id, account_id, amount
    """), {**params, "hoy": hoy}).mappings().one()


# Lanza un rechazo de reserva con estado HTTP y código de error.
def rechazar_reserva(estado: int, codigo: str):
    raise MovimientoRechazado(estado, {"code": codigo})
