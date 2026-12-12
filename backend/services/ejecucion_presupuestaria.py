from decimal import Decimal

from sqlalchemy import text


GASTO_EJECUTADO_BASE = """
           COALESCE((
               SELECT SUM(t.amount)
               FROM qori.transactions t
               JOIN qori.accounts a ON a.id = t.account_id AND a.user_id = t.user_id
               WHERE t.user_id = b.user_id AND a.currency = b.currency
                 AND t.type = 'EXPENSE' AND t.status = 'CONFIRMED'
                 AND t.occurred_on >= b.month_start
                 AND t.occurred_on < b.month_start + INTERVAL '1 month'
                 AND (b.category_id IS NULL OR t.category_id = b.category_id)
                 AND (b.account_id IS NULL OR t.account_id = b.account_id)
                 {periodo}
           ), 0)
"""

GASTO_EJECUTADO_SQL = GASTO_EJECUTADO_BASE.format(periodo="")
GASTO_EN_PERIODO_SQL = GASTO_EJECUTADO_BASE.format(periodo="AND t.occurred_on BETWEEN :desde AND :hasta")

EJECUCION_SQL = text(f"""
    SELECT b.amount AS limite, b.currency AS moneda,
           {GASTO_EJECUTADO_SQL} AS ejecutado
    FROM qori.budgets b
    WHERE b.id = :budget_id AND b.user_id = :user_id
""")


# "HU 23 aquí empieza"
# Consulta el importe ejecutado de un presupuesto y resume sus métricas.
def consultar_ejecucion(connection, user_id, budget_id):
    fila = connection.execute(EJECUCION_SQL, {
        "user_id": user_id, "budget_id": budget_id,
    }).mappings().one_or_none()
    if fila is None:
        return None

    return resumir_ejecucion(fila)


# Calcula el saldo restante y porcentaje ejecutado a partir del límite y gasto.
def resumir_ejecucion(fila):
    limite = Decimal(fila["limite"])
    ejecutado = Decimal(fila["ejecutado"])
    porcentaje = round(ejecutado * 100 / limite, 2) if limite > 0 else Decimal("0")
    return {
        "limite": limite,
        "ejecutado": ejecutado,
        "restante": limite - ejecutado,
        "porcentaje": porcentaje,
        "moneda": fila["moneda"],
    }
