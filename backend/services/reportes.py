from decimal import Decimal

from sqlalchemy import text

from services.ejecucion_presupuestaria import GASTO_EN_PERIODO_SQL, resumir_ejecucion
from services.grupos import acceso_grupo
from services.grupos_deudas import CUOTAS_PENDIENTES
from services.metas import porcentaje_meta


# "HU 36 aquí empieza"
# Resume ingresos, gastos y porcentajes por categoría en el periodo y moneda.
def movimientos(conexion, usuario, desde, hasta, moneda):
    filas = conexion.execute(text("""
        SELECT t.type AS tipo, c.name AS categoria, SUM(t.amount) AS importe
        FROM qori.transactions t
        JOIN qori.accounts a ON a.id = t.account_id AND a.user_id = t.user_id
        LEFT JOIN qori.categories c ON c.id = t.category_id
        WHERE t.user_id = :usuario AND a.currency = :moneda AND t.status = 'CONFIRMED'
          AND t.occurred_on BETWEEN :desde AND :hasta
        GROUP BY t.type, c.id, c.name
        ORDER BY t.type, importe DESC, c.name
    """), {"usuario": usuario, "desde": desde, "hasta": hasta, "moneda": moneda}).mappings().all()
    ingresos = sum((f["importe"] for f in filas if f["tipo"] == "INCOME"), Decimal("0"))
    gastos = sum((f["importe"] for f in filas if f["tipo"] == "EXPENSE"), Decimal("0"))

    # "HU 37 aquí empieza"
    resumen = [
        fila("INCOME", importe=ingresos, moneda=moneda),
        fila("EXPENSE", importe=gastos, moneda=moneda),
        fila("BALANCE", importe=ingresos - gastos, moneda=moneda),
    ]
    categorias = [
        fila(
            f["tipo"] + "_CATEGORY", nombre=f["categoria"], importe=f["importe"], moneda=moneda,
            porcentaje=porcentaje_meta(f["importe"], ingresos if f["tipo"] == "INCOME" else gastos),
        )
        for f in filas
    ]
    return resumen + categorias


# "HU 38 aquí empieza"
# Consolida la ejecución de presupuestos y el avance de metas del periodo.
def planificacion(conexion, usuario, desde, hasta, moneda):
    parametros = {"usuario": usuario, "desde": desde, "hasta": hasta, "moneda": moneda}
    presupuestos = conexion.execute(text(f"""
        SELECT c.name AS nombre, a.name AS cuenta, b.month_start AS fecha, b.amount AS limite,
               b.currency AS moneda, {GASTO_EN_PERIODO_SQL} AS ejecutado
        FROM qori.budgets b
        LEFT JOIN qori.categories c ON c.id = b.category_id
        LEFT JOIN qori.accounts a ON a.id = b.account_id AND a.user_id = b.user_id
        WHERE b.user_id = :usuario AND b.currency = :moneda
          AND b.month_start BETWEEN date_trunc('month', CAST(:desde AS date)) AND :hasta
        ORDER BY b.month_start, c.name, a.name, b.id
    """), parametros).mappings().all()
    filas = []
    for presupuesto in presupuestos:
        calculo = resumir_ejecucion(presupuesto)
        filas.append(fila(
            "BUDGET", nombre=presupuesto["nombre"], detalle=presupuesto["cuenta"], fecha=presupuesto["fecha"],
            moneda=moneda, importe=calculo["ejecutado"], limite=calculo["limite"],
            restante=calculo["restante"], porcentaje=calculo["porcentaje"],
        ))

    metas = conexion.execute(text("""
        SELECT g.name AS nombre, g.target_amount AS objetivo, COALESCE(SUM(r.amount), 0) AS reservado
        FROM qori.goals g
        LEFT JOIN qori.goal_reservations r ON r.goal_id = g.id AND r.reserved_on <= :hasta
          AND (r.reversed_at IS NULL OR (r.reversed_at AT TIME ZONE 'America/Lima')::date > :hasta)
        WHERE g.user_id = :usuario AND g.currency = :moneda
          AND (g.created_at AT TIME ZONE 'America/Lima')::date <= :hasta
        GROUP BY g.id
        ORDER BY g.name, g.id
    """), parametros).mappings().all()
    return filas + [
        fila("GOAL", nombre=meta["nombre"], fecha=hasta, moneda=moneda, importe=meta["reservado"],
             limite=meta["objetivo"], restante=max(Decimal("0"), meta["objetivo"] - meta["reservado"]),
             porcentaje=porcentaje_meta(meta["reservado"], meta["objetivo"]))
        for meta in metas
    ]


# "HU 39 aquí empieza"
# Devuelve las cuotas y liquidaciones del grupo para el periodo y moneda solicitados.
def grupo(conexion, usuario, grupo_id, desde, hasta, moneda):
    datos = acceso_grupo(conexion, grupo_id, usuario)
    parametros = {"grupo": grupo_id, "desde": desde, "hasta": hasta, "moneda": moneda}
    cuotas = conexion.execute(text(f"""
        SELECT t.occurred_on AS fecha, t.description AS nombre, p.display_name AS pagador,
               d.display_name AS participante, s.amount AS importe,
               COALESCE(pendientes.pendiente, 0) AS restante
        FROM qori.group_expenses g
        JOIN qori.transactions t ON t.id = g.personal_transaction_id AND t.status = 'CONFIRMED'
        JOIN qori.accounts a ON a.id = t.account_id AND a.user_id = t.user_id
        JOIN qori.group_expense_splits s ON s.group_expense_id = g.id
        JOIN qori.group_members mp ON mp.id = g.paid_by_member_id AND mp.group_id = g.group_id
        JOIN qori.profiles p ON p.user_id = mp.user_id
        JOIN qori.group_members md ON md.id = s.member_id AND md.group_id = g.group_id
        JOIN qori.profiles d ON d.user_id = md.user_id
        LEFT JOIN ({CUOTAS_PENDIENTES}) pendientes ON pendientes.id = s.id
        WHERE g.group_id = :grupo AND g.cancelled_at IS NULL
          AND a.currency = :moneda AND t.occurred_on BETWEEN :desde AND :hasta
        ORDER BY fecha, g.id, s.id
    """), parametros).mappings().all()
    pagos = conexion.execute(text("""
        SELECT s.settled_on AS fecha, s.amount AS importe, p.display_name AS pagador,
               r.display_name AS participante
        FROM qori.group_settlements s
        JOIN qori.group_members mp ON mp.id = s.from_member_id AND mp.group_id = s.group_id
        JOIN qori.profiles p ON p.user_id = mp.user_id
        JOIN qori.group_members mr ON mr.id = s.to_member_id AND mr.group_id = s.group_id
        JOIN qori.profiles r ON r.user_id = mr.user_id
        WHERE s.group_id = :grupo AND s.currency = :moneda AND s.settled_on BETWEEN :desde AND :hasta
        ORDER BY fecha, s.id
    """), parametros).mappings().all()
    return [
        fila("SHARE", moneda=moneda, grupo=datos["nombre"], **cuota) for cuota in cuotas
    ] + [
        fila("SETTLEMENT", moneda=moneda, grupo=datos["nombre"], **pago) for pago in pagos
    ]


# Construye una fila del reporte con su tipo y los campos calculados.
def fila(tipo, **datos):
    return {"tipo": tipo, **datos}
