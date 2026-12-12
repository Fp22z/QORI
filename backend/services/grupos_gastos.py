from decimal import Decimal

from sqlalchemy import text

from services.grupos import acceso_grupo, auditar_grupo, comprobar_miembros, rechazar_grupo
from services.movimientos_confirmados import (
    cuenta_del_movimiento, guardar_movimiento, hoy_lima, huella_movimiento, movimiento_previo,
)


# "HU 29 aquí empieza"
# Calcula cuotas manuales o reparte el importe equitativamente en centavos.
def calcular_cuotas(datos):
    ordenadas = sorted(datos.cuotas, key=lambda cuota: cuota.participante_id)
    if datos.modo == "MANUAL":
        return [(cuota.participante_id, cuota.importe) for cuota in ordenadas]
    centavos = int(datos.importe * 100)
    base, sobrante = divmod(centavos, len(ordenadas))
    return [
        (cuota.participante_id, Decimal(base + (indice < sobrante)) / 100)
        for indice, cuota in enumerate(ordenadas)
    ]


# Registra el gasto personal y sus cuotas asignadas a los miembros del grupo.
def registrar_gasto_grupal(conexion, grupo, usuario, datos):
    acceso = acceso_grupo(conexion, grupo, usuario, escritura=True)
    cuotas = calcular_cuotas(datos)
    clave = f"grupo:gasto:{datos.solicitud_id}"
    huella = huella_movimiento(
        grupo, datos.cuenta_id, datos.categoria_id, datos.descripcion, datos.modo,
        f"{datos.importe:.2f}", [(miembro, f"{importe:.2f}") for miembro, importe in cuotas],
    )
    previo = movimiento_previo(conexion, usuario, clave, huella)
    if previo is not None:
        gasto = conexion.execute(text("""
            SELECT id FROM qori.group_expenses WHERE group_id = :grupo AND personal_transaction_id = :previo
        """), {"grupo": grupo, "previo": previo}).scalar_one_or_none()
        if gasto is None:
            rechazar_grupo(409, "REFERENCIA_GRUPO_USADA")
        return {"id": gasto}

    comprobar_miembros(conexion, grupo, [miembro for miembro, _ in cuotas])
    fecha = hoy_lima()
    cuenta_del_movimiento(conexion, usuario, datos.cuenta_id, datos.categoria_id, "EXPENSE", fecha)
    movimiento = guardar_movimiento(
        conexion, usuario, datos.cuenta_id, datos.categoria_id, "EXPENSE", datos.importe,
        fecha, datos.descripcion, "GROUP_EXPENSE", clave, huella,
    )
    gasto = conexion.execute(text("""
        INSERT INTO qori.group_expenses
            (group_id, paid_by_member_id, personal_transaction_id, split_mode, description)
        VALUES (:grupo, :pagador, :movimiento, :modo, :descripcion)
        RETURNING id
    """), {"grupo": grupo, "pagador": acceso["miembro_id"], "movimiento": movimiento,
           "modo": datos.modo, "descripcion": datos.descripcion}).scalar_one()
    conexion.execute(text("""
        INSERT INTO qori.group_expense_splits (group_expense_id, member_id, amount)
        VALUES (:gasto, :miembro, :importe)
    """), [{"gasto": gasto, "miembro": miembro, "importe": importe} for miembro, importe in cuotas])
    auditar_grupo(conexion, usuario, "GROUP_EXPENSE_CREATED", "GROUP_EXPENSE", gasto,
                  {"grupo": grupo, "movimiento": movimiento, "cuotas": cuotas}, datos.solicitud_id)
    return {"id": gasto}


# Agrupa los gastos confirmados del grupo junto con sus cuotas y participantes.
def listar_gastos(conexion, grupo):
    filas = conexion.execute(text("""
        SELECT g.id, g.description AS descripcion, g.paid_by_member_id AS pagador_id,
               t.amount AS importe, a.currency AS moneda, t.occurred_on AS fecha,
               s.member_id AS participante_id, s.amount AS cuota, p.display_name AS participante_nombre,
               pp.display_name AS pagador_nombre
        FROM qori.group_expenses g
        JOIN qori.transactions t ON t.id = g.personal_transaction_id AND t.status = 'CONFIRMED'
        JOIN qori.accounts a ON a.id = t.account_id AND a.user_id = t.user_id
        JOIN qori.group_expense_splits s ON s.group_expense_id = g.id
        JOIN qori.group_members m ON m.id = s.member_id AND m.group_id = g.group_id
        JOIN qori.profiles p ON p.user_id = m.user_id
        JOIN qori.group_members mp ON mp.id = g.paid_by_member_id AND mp.group_id = g.group_id
        JOIN qori.profiles pp ON pp.user_id = mp.user_id
        WHERE g.group_id = :grupo AND g.cancelled_at IS NULL
        ORDER BY t.occurred_on DESC, g.created_at DESC, g.id, m.id
    """), {"grupo": grupo}).mappings().all()
    gastos = {}
    for fila in filas:
        if fila["id"] not in gastos:
            gastos[fila["id"]] = {campo: fila[campo] for campo in (
                "id", "descripcion", "pagador_id", "pagador_nombre", "importe", "moneda", "fecha"
            )}
            gastos[fila["id"]]["cuotas"] = []
        gastos[fila["id"]]["cuotas"].append({
            "participante_id": fila["participante_id"], "nombre": fila["participante_nombre"],
            "importe": fila["cuota"],
        })
    return list(gastos.values())
