from datetime import datetime
from hashlib import sha256
from json import dumps
from zoneinfo import ZoneInfo

from sqlalchemy import text

from services.errores import MovimientoRechazado
from services.saldos import AVAILABLE_BALANCE_SQL


# Devuelve la fecha actual según la zona horaria de Lima.
def hoy_lima():
    return datetime.now(ZoneInfo("America/Lima")).date()


# Genera una huella estable de los datos usados para reconocer reintentos.
def huella_movimiento(*datos):
    return sha256(dumps(datos, default=str, ensure_ascii=False).encode()).hexdigest()


# Busca un movimiento previo y rechaza la clave si corresponde a otros datos.
def movimiento_previo(conexion, usuario, clave, huella):
    movimiento = conexion.execute(text("""
        SELECT id, request_hash FROM qori.transactions
        WHERE user_id = :usuario AND idempotency_key = :clave
    """), {"usuario": usuario, "clave": clave}).mappings().one_or_none()
    if movimiento is not None and movimiento["request_hash"] != huella:
        raise MovimientoRechazado(409, {"code": "REFERENCIA_GRUPO_USADA"})
    return movimiento["id"] if movimiento is not None else None


# Valida y bloquea la cuenta y la categoría antes de registrar un movimiento.
def cuenta_del_movimiento(conexion, usuario, cuenta, categoria, tipo, fecha, moneda=None):
    datos = conexion.execute(text("""
        SELECT currency, opening_on FROM qori.accounts
        WHERE id = :cuenta AND user_id = :usuario AND status = 'ACTIVE'
        FOR UPDATE
    """), {"cuenta": cuenta, "usuario": usuario}).mappings().one_or_none()
    if datos is None:
        raise MovimientoRechazado(404, {"code": "CUENTA_NO_DISPONIBLE"})
    if moneda is not None and moneda != datos["currency"]:
        raise MovimientoRechazado(422, {"code": "MONEDAS_DISTINTAS"})
    if fecha < datos["opening_on"]:
        raise MovimientoRechazado(422, {"code": "FECHA_GRUPO_INVALIDA"})
    valida = conexion.execute(text("""
        SELECT id FROM qori.categories
        WHERE id = :categoria AND status = 'ACTIVE' AND type = :tipo
          AND (is_system OR user_id = :usuario)
        FOR SHARE
    """), {"categoria": categoria, "tipo": tipo, "usuario": usuario}).scalar_one_or_none()
    if valida is None:
        raise MovimientoRechazado(422, {"code": "CATEGORIA_GRUPO_INVALIDA"})
    return datos["currency"]


# Inserta un movimiento confirmado y verifica el saldo disponible si es un gasto.
def guardar_movimiento(conexion, usuario, cuenta, categoria, tipo, importe, fecha,
                        descripcion, origen, clave, huella):
    if tipo == "EXPENSE":
        saldo = conexion.execute(text(AVAILABLE_BALANCE_SQL), {
            "account_id": cuenta, "user_id": usuario,
        }).scalar_one()
        if importe > saldo:
            raise MovimientoRechazado(422, {"code": "SALDO_INSUFICIENTE"})
    return conexion.execute(text("""
        INSERT INTO qori.transactions (
            user_id, account_id, category_id, type, amount, occurred_on, description,
            status, source, confirmed_at, idempotency_key, request_hash
        )
        VALUES (:usuario, :cuenta, :categoria, :tipo, :importe, :fecha, :descripcion,
                'CONFIRMED', :origen, CURRENT_TIMESTAMP, :clave, :huella)
        RETURNING id
    """), {
        "usuario": usuario, "cuenta": cuenta, "categoria": categoria, "tipo": tipo, "importe": importe,
        "fecha": fecha, "descripcion": descripcion, "origen": origen, "clave": clave, "huella": huella,
    }).scalar_one()
