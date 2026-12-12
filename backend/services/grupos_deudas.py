from decimal import Decimal

from sqlalchemy import text

from services.grupos import acceso_grupo, auditar_grupo, comprobar_miembros, rechazar_grupo
from services.movimientos_confirmados import (
    cuenta_del_movimiento, guardar_movimiento, hoy_lima, huella_movimiento, movimiento_previo,
)


# "HU 30 aquí empieza"
CUOTAS_PENDIENTES = """
    SELECT s.id, s.member_id AS deudor_id, g.paid_by_member_id AS acreedor_id, a.currency AS moneda,
           s.amount - COALESCE((
               SELECT SUM(x.amount) FROM qori.settlement_allocations x WHERE x.expense_split_id = s.id
           ), 0) AS pendiente, t.occurred_on, g.created_at
    FROM qori.group_expenses g
    JOIN qori.group_expense_splits s ON s.group_expense_id = g.id
    JOIN qori.group_members m ON m.id = s.member_id AND m.group_id = g.group_id
    JOIN qori.transactions t ON t.id = g.personal_transaction_id AND t.status = 'CONFIRMED'
    JOIN qori.accounts a ON a.id = t.account_id AND a.user_id = t.user_id
    WHERE g.group_id = :grupo AND g.cancelled_at IS NULL AND s.member_id <> g.paid_by_member_id
"""


# Resume las cuotas pendientes del miembro como deudor o acreedor y por moneda.
def listar_deudas(conexion, grupo, miembro):
    return conexion.execute(text(f"""
        SELECT deudor_id, acreedor_id, moneda, SUM(pendiente) AS importe
        FROM ({CUOTAS_PENDIENTES}) cuotas
        WHERE pendiente > 0 AND (deudor_id = :miembro OR acreedor_id = :miembro)
        GROUP BY deudor_id, acreedor_id, moneda
        ORDER BY moneda, deudor_id, acreedor_id
    """), {"grupo": grupo, "miembro": miembro}).mappings().all()


# Lista liquidaciones aún no recibidas por el miembro acreedor.
def listar_recepciones(conexion, grupo, miembro):
    return conexion.execute(text("""
        SELECT id, from_member_id AS deudor_id, currency AS moneda, amount AS importe, settled_on AS fecha
        FROM qori.group_settlements
        WHERE group_id = :grupo AND to_member_id = :miembro AND receiver_transaction_id IS NULL
        ORDER BY settled_on, id
    """), {"grupo": grupo, "miembro": miembro}).mappings().all()


# "HU 31 aquí empieza"
# Registra un pago y lo aplica a las deudas más antiguas del acreedor.
def registrar_liquidacion(conexion, grupo, usuario, datos):
    acceso = acceso_grupo(conexion, grupo, usuario, escritura=True)
    deudor = acceso["miembro_id"]
    clave = f"grupo:pago:{datos.solicitud_id}"
    huella = huella_movimiento(
        grupo, datos.acreedor_id, datos.cuenta_id, datos.categoria_id, datos.moneda, f"{datos.importe:.2f}"
    )
    previo = movimiento_previo(conexion, usuario, clave, huella)
    if previo is not None:
        liquidacion = conexion.execute(text("""
            SELECT id FROM qori.group_settlements WHERE group_id = :grupo AND payer_transaction_id = :previo
        """), {"grupo": grupo, "previo": previo}).scalar_one_or_none()
        if liquidacion is None:
            rechazar_grupo(409, "REFERENCIA_GRUPO_USADA")
        return {"id": liquidacion}

    if deudor == datos.acreedor_id:
        rechazar_grupo(422, "PARTICIPANTES_INVALIDOS")
    comprobar_miembros(conexion, grupo, [datos.acreedor_id])
    cuotas = conexion.execute(text(f"""
        SELECT id, pendiente FROM ({CUOTAS_PENDIENTES}) cuotas
        WHERE deudor_id = :deudor AND acreedor_id = :acreedor AND moneda = :moneda AND pendiente > 0
        ORDER BY occurred_on, created_at, id
    """), {"grupo": grupo, "deudor": deudor, "acreedor": datos.acreedor_id,
           "moneda": datos.moneda}).mappings().all()
    pendiente = sum((cuota["pendiente"] for cuota in cuotas), Decimal("0"))
    if datos.importe > pendiente:
        rechazar_grupo(422, "LIQUIDACION_EXCEDE_DEUDA")

    fecha = hoy_lima()
    cuenta_del_movimiento(conexion, usuario, datos.cuenta_id, datos.categoria_id, "EXPENSE", fecha, datos.moneda)
    salida = guardar_movimiento(
        conexion, usuario, datos.cuenta_id, datos.categoria_id, "EXPENSE", datos.importe, fecha,
        "Liquidación de grupo", "GROUP_SETTLEMENT", clave, huella,
    )
    liquidacion = conexion.execute(text("""
        INSERT INTO qori.group_settlements
            (group_id, from_member_id, to_member_id, amount, currency, settled_on,
             payer_transaction_id, payer_confirmed_at, idempotency_key, request_hash)
        VALUES (:grupo, :deudor, :acreedor, :importe, :moneda, :fecha, :salida, CURRENT_TIMESTAMP, :clave, :huella)
        RETURNING id
    """), {"grupo": grupo, "deudor": deudor, "acreedor": datos.acreedor_id, "importe": datos.importe,
           "moneda": datos.moneda, "fecha": fecha, "salida": salida, "clave": clave, "huella": huella}).scalar_one()
    restante = datos.importe
    aplicaciones = []
    # Aplicamos el abono a las cuotas más antiguas antes de pasar a las siguientes.
    for cuota in cuotas:
        aplicado = min(restante, cuota["pendiente"])
        aplicaciones.append({"liquidacion": liquidacion, "cuota": cuota["id"], "importe": aplicado})
        restante -= aplicado
        if restante == 0:
            break
    conexion.execute(text("""
        INSERT INTO qori.settlement_allocations (settlement_id, expense_split_id, amount)
        VALUES (:liquidacion, :cuota, :importe)
    """), aplicaciones)
    auditar_grupo(conexion, usuario, "GROUP_SETTLEMENT_CREATED", "GROUP_SETTLEMENT", liquidacion,
                  {"grupo": grupo, "importe": datos.importe, "moneda": datos.moneda}, datos.solicitud_id)
    return {"id": liquidacion}


# Registra el ingreso de una liquidación en la cuenta del acreedor.
def recibir_liquidacion(conexion, grupo, liquidacion, usuario, datos):
    acceso = acceso_grupo(conexion, grupo, usuario, escritura=True)
    pago = conexion.execute(text("""
        SELECT amount, currency, settled_on, receiver_transaction_id FROM qori.group_settlements
        WHERE id = :liquidacion AND group_id = :grupo AND to_member_id = :miembro
    """), {"liquidacion": liquidacion, "grupo": grupo, "miembro": acceso["miembro_id"]}).mappings().one_or_none()
    if pago is None:
        rechazar_grupo(404, "RECEPCION_NO_DISPONIBLE")

    clave = f"grupo:recepcion:{liquidacion}"
    huella = huella_movimiento(grupo, liquidacion, datos.cuenta_id, datos.categoria_id)
    if pago["receiver_transaction_id"] is not None:
        if movimiento_previo(conexion, usuario, clave, huella) == pago["receiver_transaction_id"]:
            return {"id": liquidacion}
        rechazar_grupo(409, "REFERENCIA_GRUPO_USADA")

    fecha = pago["settled_on"]
    cuenta_del_movimiento(conexion, usuario, datos.cuenta_id, datos.categoria_id, "INCOME", fecha, pago["currency"])
    ingreso = guardar_movimiento(
        conexion, usuario, datos.cuenta_id, datos.categoria_id, "INCOME", pago["amount"], fecha,
        "Recepción de liquidación de grupo", "GROUP_SETTLEMENT", clave, huella,
    )
    conexion.execute(text("""
        UPDATE qori.group_settlements
        SET receiver_transaction_id = :ingreso, receiver_confirmed_at = CURRENT_TIMESTAMP
        WHERE id = :liquidacion AND group_id = :grupo
    """), {"ingreso": ingreso, "liquidacion": liquidacion, "grupo": grupo})
    auditar_grupo(conexion, usuario, "GROUP_SETTLEMENT_RECEIVED", "GROUP_SETTLEMENT", liquidacion,
                  {"grupo": grupo, "movimiento": ingreso})
    return {"id": liquidacion}
