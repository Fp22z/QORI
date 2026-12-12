from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from database import engine
from models.grupos import (
    CrearGrupo, DetalleGrupo, GrupoResumen, IdentificadorGrupo, InvitarParticipante, RecibirLiquidacion,
    RegistrarGastoGrupo, RegistrarLiquidacion, ResponderInvitacion,
)
from routers.session import require_user_id
from services.errores import MovimientoRechazado
from services.grupos import (
    acceso_grupo, crear_grupo, invitar_participante, listar_grupos, listar_participantes, responder_invitacion,
)
from services.grupos_deudas import listar_deudas, listar_recepciones, recibir_liquidacion, registrar_liquidacion
from services.grupos_gastos import listar_gastos, registrar_gasto_grupal

router = APIRouter(prefix="/grupos")


# Ejecuta una operación de grupo en una transacción y convierte sus errores.
def escribir(operacion, *datos):
    try:
        with engine.begin() as conexion:
            conexion.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            return operacion(conexion, *datos)
    except MovimientoRechazado as error:
        raise HTTPException(error.status_code, error.detail) from error
    except SQLAlchemyError as error:
        raise HTTPException(503, {"code": "GRUPOS_NO_DISPONIBLE"}) from error


# "HU 27 aquí empieza"
# Lista los grupos activos o con invitación del usuario autenticado.
@router.get("", response_model=list[GrupoResumen])
def consultar_grupos(usuario: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as conexion:
            return listar_grupos(conexion, usuario)
    except SQLAlchemyError as error:
        raise HTTPException(503, {"code": "GRUPOS_NO_DISPONIBLE"}) from error


# Crea un grupo y registra al usuario autenticado como propietario.
@router.post("", status_code=201, response_model=IdentificadorGrupo)
def nuevo_grupo(datos: CrearGrupo, usuario: UUID = Depends(require_user_id)):
    return escribir(crear_grupo, usuario, datos)


# Obtiene el detalle del grupo con participantes, gastos, deudas y recepciones.
@router.get("/{grupo}", response_model=DetalleGrupo)
def consultar_grupo(grupo: UUID, usuario: UUID = Depends(require_user_id)):
    try:
        with engine.begin() as conexion:
            conexion.execute(text("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY"))
            acceso = acceso_grupo(conexion, grupo, usuario)
            miembro = acceso["miembro_id"]
            return {
                **acceso,
                "participantes": listar_participantes(conexion, grupo, acceso["rol"] == "OWNER"),
                "gastos": listar_gastos(conexion, grupo),
                "deudas": listar_deudas(conexion, grupo, miembro),
                "recepciones": listar_recepciones(conexion, grupo, miembro),
            }
    except MovimientoRechazado as error:
        raise HTTPException(error.status_code, error.detail) from error
    except SQLAlchemyError as error:
        raise HTTPException(503, {"code": "GRUPOS_NO_DISPONIBLE"}) from error


# "HU 28 aquí empieza"
# Invita por correo a una persona al grupo.
@router.post("/{grupo}/invitaciones", status_code=201, response_model=IdentificadorGrupo)
def invitar(grupo: UUID, datos: InvitarParticipante, usuario: UUID = Depends(require_user_id)):
    return escribir(invitar_participante, grupo, usuario, datos.correo)


# Registra si el usuario autenticado acepta o declina la invitación.
@router.post("/{grupo}/invitaciones/respuesta", response_model=IdentificadorGrupo)
def responder(grupo: UUID, datos: ResponderInvitacion, usuario: UUID = Depends(require_user_id)):
    return escribir(responder_invitacion, grupo, usuario, datos.aceptar)


# "HU 29 aquí empieza"
# Registra un gasto del grupo y distribuye sus cuotas entre los participantes.
@router.post("/{grupo}/gastos", status_code=201, response_model=IdentificadorGrupo)
def guardar_gasto(grupo: UUID, datos: RegistrarGastoGrupo, usuario: UUID = Depends(require_user_id)):
    return escribir(registrar_gasto_grupal, grupo, usuario, datos)


# "HU 31 aquí empieza"
# Registra el pago del usuario a un acreedor del grupo.
@router.post("/{grupo}/liquidaciones", status_code=201, response_model=IdentificadorGrupo)
def guardar_pago(grupo: UUID, datos: RegistrarLiquidacion, usuario: UUID = Depends(require_user_id)):
    return escribir(registrar_liquidacion, grupo, usuario, datos)


# Registra en una cuenta propia la recepción de una liquidación del grupo.
@router.post("/{grupo}/liquidaciones/{liquidacion}/recepcion", response_model=IdentificadorGrupo)
def confirmar_recepcion(grupo: UUID, liquidacion: UUID, datos: RecibirLiquidacion,
                        usuario: UUID = Depends(require_user_id)):
    return escribir(recibir_liquidacion, grupo, liquidacion, usuario, datos)
