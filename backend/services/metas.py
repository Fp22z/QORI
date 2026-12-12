from decimal import Decimal
from json import dumps
from uuid import uuid4

from sqlalchemy import text


# "HU 26 aquí empieza"
# Lista las metas y calcula el porcentaje reservado de cada objetivo.
def listar_metas(conexion, user_id):
    filas = conexion.execute(text("""
        SELECT g.id, g.name, g.target_amount, g.currency, g.status,
               COALESCE(SUM(r.amount), 0) AS reserved_amount
        FROM qori.goals g
        LEFT JOIN qori.goal_reservations r ON r.goal_id = g.id AND r.status = 'ACTIVE'
        WHERE g.user_id = :user_id
        GROUP BY g.id
        ORDER BY g.created_at DESC, g.id
    """), {"user_id": user_id}).mappings().all()
    return [
        {**fila, "progress_percent": porcentaje_meta(fila["reserved_amount"], fila["target_amount"])}
        for fila in filas
    ]


# Calcula el avance porcentual y evita dividir entre un objetivo nulo o negativo.
def porcentaje_meta(reservado: Decimal, objetivo: Decimal) -> Decimal:
    return round(reservado * 100 / objetivo, 2) if objetivo > 0 else Decimal("0")


# Crea una meta o devuelve la existente cuando se reintenta la misma solicitud.
def crear_meta(conexion, user_id, datos):
    parametros = {**datos.model_dump(), "user_id": user_id}
    meta = conexion.execute(text("""
        INSERT INTO qori.goals (id, user_id, name, target_amount, currency)
        SELECT :request_id, user_id, :name, :target_amount, :currency
        FROM qori.profiles WHERE user_id = :user_id
        ON CONFLICT (id) DO NOTHING
        RETURNING id, name, target_amount, currency, status
    """), parametros).mappings().one_or_none()
    if meta is not None:
        registrar_cambio(conexion, user_id, "GOAL_CREATED", datos.request_id, None, meta)
        return meta

    # Si el primer envío se guardó, devolvemos la misma meta al reintentar.
    return conexion.execute(text("""
        SELECT id, name, target_amount, currency, status
        FROM qori.goals
        WHERE id = :request_id AND user_id = :user_id
          AND name = :name AND target_amount = :target_amount AND currency = :currency
    """), parametros).mappings().one_or_none()


# Actualiza una meta editable y registra los cambios en auditoría.
def editar_meta(conexion, user_id, meta_id, datos):
    parametros = {**datos.model_dump(), "user_id": user_id, "meta_id": meta_id}
    anterior = conexion.execute(text("""
        SELECT id, name, target_amount, currency, status
        FROM qori.goals
        WHERE id = :meta_id AND user_id = :user_id AND status IN ('ACTIVE', 'PAUSED')
        FOR UPDATE
    """), parametros).mappings().one_or_none()
    if anterior is None or (anterior["name"] == datos.name and anterior["target_amount"] == datos.target_amount):
        return anterior

    # Editamos la misma fila para que las reservas mantengan su vínculo y su moneda.
    meta = conexion.execute(text("""
        UPDATE qori.goals
        SET name = :name, target_amount = :target_amount
        WHERE id = :meta_id AND user_id = :user_id
        RETURNING id, name, target_amount, currency, status
    """), parametros).mappings().one()
    registrar_cambio(conexion, user_id, "GOAL_UPDATED", uuid4(), anterior, meta)
    return meta


# Guarda en auditoría los valores anteriores y posteriores de una meta.
def registrar_cambio(conexion, user_id, accion, request_id, antes, despues):
    conexion.execute(text("""
        INSERT INTO qori.audit_logs
            (actor_user_id, action, entity_type, entity_id, request_id, before_values, after_values)
        VALUES (:user_id, :accion, 'GOAL', :meta_id, :request_id, CAST(:antes AS jsonb), CAST(:despues AS jsonb))
    """), {
        "user_id": user_id, "accion": accion, "meta_id": despues["id"], "request_id": request_id,
        "antes": dumps(dict(antes), default=str) if antes is not None else None,
        "despues": dumps(dict(despues), default=str),
    })
