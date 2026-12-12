from datetime import datetime
from decimal import Decimal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from database import engine
from routers.session import require_user_id
from services.ejecucion_presupuestaria import GASTO_EJECUTADO_SQL

router = APIRouter(prefix="/alertas")


class Aviso(BaseModel):
    id: UUID
    categoria: str | None
    umbral: int
    ejecutado: Decimal
    limite: Decimal
    moneda: str
    fecha: datetime
    leida: bool


# "HU 35 aquí empieza"
# Crea avisos de presupuesto alcanzado que falten y lista los del usuario.
@router.get("", response_model=list[Aviso])
def listar_alertas(usuario: UUID = Depends(require_user_id)):
    try:
        with engine.begin() as conexion:
            # Conservamos un aviso por presupuesto y porcentaje alcanzado.
            conexion.execute(text(f"""
                WITH consumo AS (
                    SELECT b.id, b.user_id, b.currency, b.amount, b.alert_threshold_percent,
                           {GASTO_EJECUTADO_SQL} AS ejecutado
                    FROM qori.budgets b
                    WHERE b.user_id = :usuario AND b.status = 'ACTIVE'
                      AND EXISTS (
                          SELECT 1 FROM (VALUES (b.alert_threshold_percent), (100)) AS opciones(umbral)
                          WHERE NOT EXISTS (
                              SELECT 1 FROM qori.financial_notifications n
                              WHERE n.budget_id = b.id AND n.threshold_percent = opciones.umbral
                          )
                      )
                )
                INSERT INTO qori.financial_notifications (
                    user_id, budget_id, threshold_percent, spent_amount, budget_amount, currency
                )
                SELECT user_id, id, umbral, ejecutado, amount, currency
                FROM consumo
                CROSS JOIN LATERAL (SELECT alert_threshold_percent AS umbral UNION SELECT 100) umbrales
                WHERE ejecutado * 100 >= amount * umbral
                ON CONFLICT (budget_id, threshold_percent) DO NOTHING
            """), {"usuario": usuario})
            return conexion.execute(text("""
                SELECT n.id, c.name AS categoria, n.threshold_percent AS umbral,
                       n.spent_amount AS ejecutado, n.budget_amount AS limite, n.currency AS moneda,
                       n.created_at AS fecha, n.read_at IS NOT NULL AS leida
                FROM qori.financial_notifications n
                JOIN qori.budgets b ON b.id = n.budget_id AND b.user_id = n.user_id
                LEFT JOIN qori.categories c ON c.id = b.category_id
                WHERE n.user_id = :usuario
                ORDER BY n.created_at DESC, n.id
            """), {"usuario": usuario}).mappings().all()
    except SQLAlchemyError as error:
        raise HTTPException(503, {"code": "ALERTAS_NO_DISPONIBLES"}) from error


# Marca como leída una alerta del usuario sin sobrescribir su primera fecha de lectura.
@router.patch("/{aviso}/lectura", status_code=204)
def leer_alerta(aviso: UUID, usuario: UUID = Depends(require_user_id)):
    try:
        with engine.begin() as conexion:
            cambio = conexion.execute(text("""
                UPDATE qori.financial_notifications SET read_at = COALESCE(read_at, CURRENT_TIMESTAMP)
                WHERE id = :aviso AND user_id = :usuario
                RETURNING id
            """), {"aviso": aviso, "usuario": usuario}).scalar_one_or_none()
    except SQLAlchemyError as error:
        raise HTTPException(503, {"code": "ALERTAS_NO_DISPONIBLES"}) from error
    if cambio is None:
        raise HTTPException(404, {"code": "AVISO_NO_DISPONIBLE"})
