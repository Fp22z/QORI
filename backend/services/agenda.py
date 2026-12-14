from calendar import monthrange
from datetime import timedelta

from sqlalchemy import text

from services.errores import MovimientoRechazado
from services.movimientos_confirmados import cuenta_del_movimiento, guardar_movimiento, hoy_lima, huella_movimiento


# "HU 32 aquí empieza"
# Crea una programación recurrente idempotente tras validar fecha, cuenta y categoría.
def programar(conexion, usuario, datos):
    parametros = {
        "id": datos.solicitud_id, "usuario": usuario, "cuenta": datos.cuenta_id,
        "categoria": datos.categoria_id, "tipo": datos.tipo, "importe": datos.importe,
        "descripcion": datos.descripcion, "fecha": datos.fecha, "frecuencia": datos.frecuencia,
    }
    conexion.execute(text("SELECT pg_advisory_xact_lock(hashtextextended(:clave, 0))"),
                     {"clave": f"agenda:{datos.solicitud_id}"})
    previa = conexion.execute(text("""
        SELECT id FROM qori.recurring_schedules
        WHERE id = :id AND user_id = :usuario AND account_id = :cuenta AND category_id = :categoria
          AND operation_type = :tipo AND amount = :importe AND description = :descripcion
          AND starts_on = :fecha AND frequency = :frecuencia
    """), parametros).scalar_one_or_none()
    if previa is not None:
        return {"id": previa}
    hoy = hoy_lima()
    if not hoy <= datos.fecha <= hoy + timedelta(days=366):
        raise MovimientoRechazado(422, {"code": "FECHA_AGENDA_INVALIDA"})
    cuenta_del_movimiento(conexion, usuario, datos.cuenta_id, datos.categoria_id, datos.tipo, datos.fecha)
    id_creado = conexion.execute(text("""
        INSERT INTO qori.recurring_schedules (
            id, user_id, account_id, category_id, operation_type, amount, description,
            frequency, interval_count, starts_on, next_due_on, status
        )
        VALUES (:id, :usuario, :cuenta, :categoria, :tipo, :importe, :descripcion,
                :frecuencia, 1, :fecha, :fecha, 'ACTIVE')
        ON CONFLICT (id) DO NOTHING
        RETURNING id
    """), parametros).scalar_one_or_none()
    if id_creado is None:
        raise MovimientoRechazado(409, {"code": "REFERENCIA_AGENDA_USADA"})
    return {"id": id_creado}


# Calcula la fecha siguiente conservando el día original en recurrencias mensuales y anuales.
def siguiente_fecha(actual, inicio, frecuencia, intervalo):
    if frecuencia == "DAILY":
        return actual + timedelta(days=intervalo)
    if frecuencia == "WEEKLY":
        return actual + timedelta(weeks=intervalo)

    # Guardamos el día original para recuperar el 31 al pasar por un mes más corto.
    meses = intervalo if frecuencia == "MONTHLY" else 12 * intervalo
    anio, mes = divmod(actual.year * 12 + actual.month - 1 + meses, 12)
    mes += 1
    return actual.replace(year=anio, month=mes, day=min(inicio.day, monthrange(anio, mes)[1]))


# Genera ocurrencias pendientes hasta la fecha límite y avanza cada programación.
def preparar_ocurrencias(conexion, usuario, hasta):
    programaciones = conexion.execute(text("""
        SELECT id, starts_on, ends_on, next_due_on, frequency, interval_count
        FROM qori.recurring_schedules
        WHERE user_id = :usuario AND status = 'ACTIVE' AND next_due_on <= :hasta
        ORDER BY id FOR UPDATE
    """), {"usuario": usuario, "hasta": hasta}).mappings().all()
    for programacion in programaciones:
        fechas = []
        fecha = programacion["next_due_on"]
        fin = programacion["ends_on"]
        while fecha <= hasta and (fin is None or fecha <= fin):
            fechas.append(fecha)
            fecha = siguiente_fecha(
                fecha, programacion["starts_on"], programacion["frequency"], programacion["interval_count"],
            )
        if fechas:
            conexion.execute(text("""
                INSERT INTO qori.recurring_occurrences (schedule_id, scheduled_for)
                SELECT :id, fecha FROM unnest(CAST(:fechas AS date[])) AS fecha
                ON CONFLICT (schedule_id, scheduled_for) DO NOTHING
            """), {"id": programacion["id"], "fechas": fechas})
        conexion.execute(text("""
            UPDATE qori.recurring_schedules SET next_due_on = :fecha, status = :estado WHERE id = :id
        """), {
            "id": programacion["id"], "fecha": fecha,
            "estado": "COMPLETED" if fin is not None and fecha > fin else "ACTIVE",
        })


# "HU 33 aquí empieza"
# Confirma una ocurrencia creando su movimiento o la marca como descartada.
def revisar(conexion, usuario, ocurrencia, confirmar):
    datos = conexion.execute(text("""
        SELECT o.status, o.scheduled_for, s.account_id, s.category_id,
               s.operation_type, s.amount, s.description
        FROM qori.recurring_occurrences o
        JOIN qori.recurring_schedules s ON s.id = o.schedule_id
        WHERE o.id = :ocurrencia AND s.user_id = :usuario
        FOR UPDATE OF o
    """), {"ocurrencia": ocurrencia, "usuario": usuario}).mappings().one_or_none()
    if datos is None:
        raise MovimientoRechazado(404, {"code": "OCURRENCIA_NO_DISPONIBLE"})
    estado = "CONFIRMED" if confirmar else "SKIPPED"
    if datos["status"] == estado:
        return
    if datos["status"] != "PENDING":
        raise MovimientoRechazado(409, {"code": "OCURRENCIA_YA_REVISADA"})

    movimiento = None
    if confirmar:
        fecha = hoy_lima()
        if datos["scheduled_for"] > fecha:
            raise MovimientoRechazado(422, {"code": "OCURRENCIA_AUN_NO_VENCE"})
        cuenta = datos["account_id"]
        categoria = datos["category_id"]
        tipo = datos["operation_type"]
        cuenta_del_movimiento(conexion, usuario, cuenta, categoria, tipo, fecha)
        movimiento = guardar_movimiento(
            conexion, usuario, cuenta, categoria, tipo, datos["amount"], fecha,
            datos["description"], "RECURRING", f"recurring:{ocurrencia}", huella_movimiento("RECURRING", ocurrencia),
        )
    conexion.execute(text("""
        UPDATE qori.recurring_occurrences
        SET status = :estado, transaction_id = :movimiento, reviewed_at = CURRENT_TIMESTAMP
        WHERE id = :ocurrencia
    """), {"estado": estado, "movimiento": movimiento, "ocurrencia": ocurrencia})


# "HU 34 aquí empieza"
# Prepara ocurrencias y devuelve el calendario de movimientos del periodo.
def calendario(conexion, usuario, desde, hasta):
    preparar_ocurrencias(conexion, usuario, hasta)
    parametros = {"usuario": usuario, "desde": desde, "hasta": hasta}
    return list(conexion.execute(text("""
        SELECT t.id, t.occurred_on AS fecha, 'CONFIRMED' AS estado, t.type AS tipo,
               t.amount AS importe, a.currency AS moneda, t.description AS descripcion,
               a.name AS cuenta, c.name AS categoria, o.scheduled_for AS fecha_programada
        FROM qori.transactions t
        LEFT JOIN qori.recurring_occurrences o ON o.transaction_id = t.id
        JOIN qori.accounts a ON a.id = t.account_id AND a.user_id = t.user_id
        JOIN qori.categories c ON c.id = t.category_id
        WHERE t.user_id = :usuario AND t.status = 'CONFIRMED' AND t.occurred_on BETWEEN :desde AND :hasta
        UNION ALL
        SELECT t.id, t.occurred_on, 'CONFIRMED', 'TRANSFER', t.amount, origen.currency,
               t.description, origen.name || ' → ' || destino.name, NULL, NULL
        FROM qori.internal_transfers t
        JOIN qori.accounts origen ON origen.id = t.from_account_id AND origen.user_id = t.user_id
        JOIN qori.accounts destino ON destino.id = t.to_account_id AND destino.user_id = t.user_id
        WHERE t.user_id = :usuario AND t.status = 'CONFIRMED' AND t.occurred_on BETWEEN :desde AND :hasta
        UNION ALL
        SELECT o.id, o.scheduled_for, o.status, s.operation_type, s.amount, a.currency,
               s.description, a.name, c.name, o.scheduled_for
        FROM qori.recurring_occurrences o
        JOIN qori.recurring_schedules s ON s.id = o.schedule_id
        JOIN qori.accounts a ON a.id = s.account_id AND a.user_id = s.user_id
        JOIN qori.categories c ON c.id = s.category_id
        WHERE s.user_id = :usuario AND o.status IN ('PENDING', 'SKIPPED')
          AND o.scheduled_for BETWEEN :desde AND :hasta
        ORDER BY fecha, estado, id
    """), parametros).mappings())
