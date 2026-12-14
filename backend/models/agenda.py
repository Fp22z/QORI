from datetime import date
from decimal import Decimal
from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, Field, StringConstraints

Tipo = Literal["INCOME", "EXPENSE"]
Frecuencia = Literal["DAILY", "WEEKLY", "MONTHLY", "YEARLY"]


class CrearProgramacion(BaseModel):
    solicitud_id: UUID
    cuenta_id: UUID
    categoria_id: UUID
    tipo: Tipo
    importe: Annotated[Decimal, Field(gt=0, max_digits=14, decimal_places=2)]
    descripcion: Annotated[str, StringConstraints(strip_whitespace=True, max_length=250)] = ""
    fecha: date
    frecuencia: Frecuencia


class RevisarOcurrencia(BaseModel):
    confirmar: bool


class CalendarioRegistro(BaseModel):
    id: UUID
    fecha: date
    estado: Literal["PENDING", "CONFIRMED", "SKIPPED"]
    tipo: Literal["INCOME", "EXPENSE", "TRANSFER"]
    importe: Decimal
    moneda: str
    descripcion: str | None
    cuenta: str
    categoria: str | None
    fecha_programada: date | None = None


class ProgramacionCreada(BaseModel):
    id: UUID
