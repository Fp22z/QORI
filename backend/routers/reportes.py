from datetime import date
from decimal import Decimal
from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from database import engine
from routers.session import require_user_id
from services import reportes
from services.errores import MovimientoRechazado

router = APIRouter(prefix="/reportes")


class FilaReporte(BaseModel):
    tipo: str
    moneda: Literal["PEN", "USD"]
    importe: Decimal
    porcentaje: Decimal | None = None
    limite: Decimal | None = None
    restante: Decimal | None = None
    nombre: str | None = None
    fecha: date | None = None
    detalle: str | None = None
    grupo: str | None = None
    pagador: str | None = None
    participante: str | None = None


# Valida los filtros y devuelve el reporte solicitado para el usuario autenticado.
@router.get("/{tipo}", response_model=list[FilaReporte])
def consultar(tipo: Literal["movimientos", "planificacion", "grupo"], desde: date, hasta: date,
              moneda: Literal["PEN", "USD"], grupo: UUID | None = None,
              usuario: UUID = Depends(require_user_id)):
    if desde > hasta or (hasta - desde).days > 366:
        raise HTTPException(422, {"code": "PERIODO_REPORTE_INVALIDO"})
    if tipo == "grupo" and grupo is None:
        raise HTTPException(422, {"code": "GRUPO_REPORTE_REQUERIDO"})
    try:
        with engine.begin() as conexion:
            conexion.execute(text("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY"))
            if tipo == "grupo":
                return reportes.grupo(conexion, usuario, grupo, desde, hasta, moneda)
            if tipo == "planificacion":
                return reportes.planificacion(conexion, usuario, desde, hasta, moneda)
            return reportes.movimientos(conexion, usuario, desde, hasta, moneda)
    except MovimientoRechazado as error:
        raise HTTPException(error.status_code, error.detail) from error
    except SQLAlchemyError as error:
        raise HTTPException(503, {"code": "REPORTE_NO_DISPONIBLE"}) from error
