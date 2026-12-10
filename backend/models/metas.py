from decimal import Decimal
from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, StringConstraints


class DatosMeta(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=120)]
    target_amount: Decimal = Field(gt=0, max_digits=19, decimal_places=2)


class CrearMeta(DatosMeta):
    currency: Literal["PEN", "USD"]
    request_id: UUID


class MetaResponse(BaseModel):
    id: UUID
    name: str
    target_amount: Decimal
    currency: Literal["PEN", "USD"]
    status: Literal["ACTIVE", "PAUSED", "COMPLETED", "CANCELLED"]


class MetaConAvance(MetaResponse):
    reserved_amount: Decimal
    progress_percent: Decimal


class ReservarMeta(BaseModel):
    model_config = ConfigDict(extra="forbid")

    account_id: UUID
    amount: Decimal = Field(gt=0, max_digits=19, decimal_places=2)
    request_id: UUID


class ReservaMetaResponse(BaseModel):
    id: UUID
    goal_id: UUID
    account_id: UUID
    amount: Decimal
