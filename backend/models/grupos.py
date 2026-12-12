from datetime import date
from decimal import Decimal
from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, StringConstraints, model_validator


Importe = Annotated[Decimal, Field(gt=0, max_digits=19, decimal_places=2)]
Moneda = Literal["PEN", "USD"]


class SolicitudGrupo(BaseModel):
    model_config = ConfigDict(extra="forbid")


class CrearGrupo(SolicitudGrupo):
    nombre: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=120)]
    solicitud_id: UUID


class InvitarParticipante(SolicitudGrupo):
    correo: Annotated[str, StringConstraints(strip_whitespace=True, min_length=3, max_length=254)]


class ResponderInvitacion(SolicitudGrupo):
    aceptar: bool


class CuotaSolicitada(SolicitudGrupo):
    participante_id: UUID
    importe: Annotated[Decimal, Field(ge=0, max_digits=19, decimal_places=2)] | None = None


class RegistrarGastoGrupo(SolicitudGrupo):
    cuenta_id: UUID
    categoria_id: UUID
    descripcion: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=250)]
    importe: Importe
    modo: Literal["EQUAL", "MANUAL"]
    cuotas: Annotated[list[CuotaSolicitada], Field(min_length=1)]
    solicitud_id: UUID

    # Comprueba que las cuotas no repitan participantes y respeten el modo de reparto.
    @model_validator(mode="after")
    def validar_cuotas(self):
        ids = {cuota.participante_id for cuota in self.cuotas}
        if len(ids) != len(self.cuotas):
            raise ValueError("Revisa los participantes del gasto.")
        if self.modo == "MANUAL":
            importes = [cuota.importe for cuota in self.cuotas]
            if None in importes or sum(importes) != self.importe:
                raise ValueError("Las cuotas deben sumar el importe del gasto.")
        elif any(cuota.importe is not None for cuota in self.cuotas):
            raise ValueError("El reparto igualitario calcula las cuotas.")
        return self


class RegistrarLiquidacion(SolicitudGrupo):
    acreedor_id: UUID
    cuenta_id: UUID
    categoria_id: UUID
    moneda: Moneda
    importe: Importe
    solicitud_id: UUID


class RecibirLiquidacion(SolicitudGrupo):
    cuenta_id: UUID
    categoria_id: UUID


class IdentificadorGrupo(BaseModel):
    id: UUID


class GrupoResumen(IdentificadorGrupo):
    nombre: str
    rol: Literal["OWNER", "MEMBER"]
    membresia: Literal["ACTIVE", "INVITED"]
    estado: Literal["ACTIVE", "ARCHIVED"]


class ParticipanteGrupo(IdentificadorGrupo):
    nombre: str
    rol: Literal["OWNER", "MEMBER"]
    estado: Literal["ACTIVE", "INVITED"]


class CuotaGrupo(BaseModel):
    participante_id: UUID
    nombre: str
    importe: Decimal


class GastoGrupo(IdentificadorGrupo):
    descripcion: str
    pagador_id: UUID
    pagador_nombre: str
    importe: Decimal
    moneda: Moneda
    fecha: date
    cuotas: list[CuotaGrupo]


class DeudaGrupo(BaseModel):
    deudor_id: UUID
    acreedor_id: UUID
    moneda: Moneda
    importe: Decimal


class RecepcionGrupo(IdentificadorGrupo):
    deudor_id: UUID
    moneda: Moneda
    importe: Decimal
    fecha: date


class DetalleGrupo(IdentificadorGrupo):
    nombre: str
    rol: Literal["OWNER", "MEMBER"]
    estado: Literal["ACTIVE", "ARCHIVED"]
    miembro_id: UUID
    participantes: list[ParticipanteGrupo]
    gastos: list[GastoGrupo]
    deudas: list[DeudaGrupo]
    recepciones: list[RecepcionGrupo]

