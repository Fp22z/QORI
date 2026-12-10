from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from database import engine
from routers.session import require_user_id
from services.metas import crear_meta, editar_meta, listar_metas
from models.metas import CrearMeta, DatosMeta, MetaConAvance, MetaResponse, ReservarMeta, ReservaMetaResponse
from services.errores import MovimientoRechazado
from services.reservas_metas import reservar_para_meta

router = APIRouter()


# "HU 24 aquí empieza"
@router.get("/metas", response_model=list[MetaConAvance])
def consultar_metas(user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as conexion:
            return listar_metas(conexion, user_id)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudieron consultar las metas.") from error


@router.post("/metas", status_code=201, response_model=MetaResponse)
def guardar_meta(datos: CrearMeta, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.begin() as conexion:
            meta = crear_meta(conexion, user_id, datos)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo guardar la meta. Intenta nuevamente.") from error
    if meta is None:
        raise HTTPException(409, "No se pudo usar la referencia de esta meta.")
    return meta


# "HU 25 aquí empieza"
@router.post("/metas/{meta_id}/reservas", status_code=201, response_model=ReservaMetaResponse)
def reservar_meta(meta_id: UUID, datos: ReservarMeta, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.begin() as conexion:
            conexion.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            return reservar_para_meta(conexion, user_id, meta_id, datos)
    except MovimientoRechazado as error:
        raise HTTPException(error.status_code, error.detail) from error
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo confirmar la reserva. Intenta nuevamente.") from error


@router.patch("/metas/{meta_id}", response_model=MetaResponse)
def actualizar_meta(meta_id: UUID, datos: DatosMeta, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.begin() as conexion:
            meta = editar_meta(conexion, user_id, meta_id, datos)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo actualizar la meta. Intenta nuevamente.") from error
    if meta is None:
        raise HTTPException(404, "La meta ya no está disponible para editar.")
    return meta
