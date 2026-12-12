from datetime import date, timedelta
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from database import engine
from models.agenda import CalendarioRegistro, CrearProgramacion, ProgramacionCreada, RevisarOcurrencia
from routers.session import require_user_id
from services.agenda import calendario, programar, revisar
from services.errores import MovimientoRechazado
from services.movimientos_confirmados import hoy_lima


router = APIRouter(prefix="/agenda")


# Ejecuta una operación de agenda dentro de una transacción y traduce sus errores.
def ejecutar(operacion, *datos):
    try:
        with engine.begin() as conexion:
            conexion.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            return operacion(conexion, *datos)
    except MovimientoRechazado as error:
        raise HTTPException(error.status_code, error.detail) from error
    except SQLAlchemyError as error:
        raise HTTPException(503, {"code": "AGENDA_NO_DISPONIBLE"}) from error


# "HU 32 aquí empieza"
# Crea una programación recurrente para el usuario autenticado.
@router.post("/programaciones", status_code=201, response_model=ProgramacionCreada)
def crear(datos: CrearProgramacion, usuario: UUID = Depends(require_user_id)):
    return ejecutar(programar, usuario, datos)


# "HU 33 aquí empieza"
# Confirma o descarta una ocurrencia pendiente de la programación.
@router.patch("/ocurrencias/{ocurrencia}", status_code=204)
def resolver(ocurrencia: UUID, datos: RevisarOcurrencia, usuario: UUID = Depends(require_user_id)):
    ejecutar(revisar, usuario, ocurrencia, datos.confirmar)


# "HU 34 aquí empieza"
# Devuelve los movimientos y ocurrencias del calendario dentro del intervalo solicitado.
@router.get("/calendario", response_model=list[CalendarioRegistro])
def consultar(desde: date, hasta: date, usuario: UUID = Depends(require_user_id)):
    if hasta < desde or (hasta - desde).days > 31 or hasta > hoy_lima() + timedelta(days=397):
        raise HTTPException(422, {"code": "FECHA_AGENDA_INVALIDA"})
    return ejecutar(calendario, usuario, desde, hasta)
