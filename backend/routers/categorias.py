from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, ConfigDict, StringConstraints
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError, SQLAlchemyError

from database import engine
from routers.session import require_user_id

router = APIRouter()
DUPLICATE_CATEGORY_NAME = "Ya tienes una categoría activa con ese nombre y tipo."


class CategoryResponse(BaseModel):
    id: UUID
    name: str


# Lista categorías activas disponibles para el tipo de movimiento indicado.
@router.get("/categorias", response_model=list[CategoryResponse])
def list_categories(tipo: Literal["INCOME", "EXPENSE"], user_id: UUID = Depends(require_user_id)):
    try:
        with engine.connect() as connection:
            rows = connection.execute(text("""
                SELECT id, name
                FROM qori.categories
                WHERE type = :type AND status = 'ACTIVE'
                  AND (is_system OR user_id = :user_id)
                ORDER BY name, id
            """), {"type": tipo, "user_id": user_id}).mappings()
            return [CategoryResponse(**row) for row in rows]
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudieron consultar las categorías.") from error


class RenameCategoryRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100)]


class CreateCategoryRequest(RenameCategoryRequest):
    type: Literal["INCOME", "EXPENSE"]


class ManagedCategoryResponse(CategoryResponse):
    is_system: bool
    status: Literal["ACTIVE", "ARCHIVED"]


# Lista categorías propias y categorías activas del sistema para administrarlas.
@router.get("/categorias/administracion", response_model=list[ManagedCategoryResponse])
def list_managed_categories(
    tipo: Literal["INCOME", "EXPENSE"],
    user_id: UUID = Depends(require_user_id),
):
    try:
        with engine.connect() as connection:
            rows = connection.execute(text("""
                SELECT id, name, is_system, status
                FROM qori.categories
                WHERE type = :type
                  AND ((is_system AND status = 'ACTIVE') OR (NOT is_system AND user_id = :user_id))
                ORDER BY status, name, id
            """), {"type": tipo, "user_id": user_id}).mappings()
            return [ManagedCategoryResponse(**row) for row in rows]
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudieron consultar las categorías.") from error


# Rechaza nombres que coincidan con una categoría activa del sistema del mismo tipo.
def check_system_category_name(connection, name: str, category_type: str):
    exists = connection.execute(text("""
        SELECT EXISTS (
            SELECT 1 FROM qori.categories
            WHERE is_system AND status = 'ACTIVE' AND type = :type
              AND lower(btrim(name)) = lower(btrim(:name))
        )
    """), {"type": category_type, "name": name}).scalar_one()
    if exists:
        raise HTTPException(409, DUPLICATE_CATEGORY_NAME)


# Convierte errores de escritura de categorías en respuestas HTTP adecuadas.
def category_write_error(error: SQLAlchemyError) -> HTTPException:
    if isinstance(error, IntegrityError):
        if getattr(getattr(error.orig, "diag", None), "constraint_name", None) == "categories_user_name":
            return HTTPException(409, DUPLICATE_CATEGORY_NAME)
    return HTTPException(503, "No se pudo guardar la categoría. Intenta nuevamente.")


# Crea una categoría propia después de validar conflictos con las del sistema.
@router.post("/categorias", status_code=201, response_model=ManagedCategoryResponse)
def create_category(category: CreateCategoryRequest, user_id: UUID = Depends(require_user_id)):
    try:
        with engine.begin() as connection:
            check_system_category_name(connection, category.name, category.type)
            row = connection.execute(text("""
                INSERT INTO qori.categories (user_id, name, type)
                SELECT user_id, :name, :type FROM qori.profiles WHERE user_id = :user_id
                RETURNING id, name, is_system, status
            """), {"user_id": user_id, "name": category.name, "type": category.type}).mappings().one_or_none()
    except SQLAlchemyError as error:
        raise category_write_error(error) from error

    if row is None:
        raise HTTPException(403, "Se requiere un perfil para crear categorías.")
    return ManagedCategoryResponse(**row)


# Renombra una categoría activa del usuario sin alterar su identidad histórica.
@router.patch("/categorias/{category_id}", response_model=ManagedCategoryResponse)
def rename_category(
    category_id: UUID,
    category: RenameCategoryRequest,
    user_id: UUID = Depends(require_user_id),
):
    params = {"category_id": category_id, "user_id": user_id, "name": category.name}
    try:
        with engine.begin() as connection:
            actual = connection.execute(text("""
                SELECT id, name, type, is_system, status FROM qori.categories
                WHERE id = :category_id AND user_id = :user_id AND NOT is_system AND status = 'ACTIVE'
                FOR UPDATE
            """), {"category_id": category_id, "user_id": user_id}).mappings().one_or_none()
            if actual is None:
                raise HTTPException(404, "Categoría propia activa no encontrada.")
            if actual["name"] == category.name:
                return ManagedCategoryResponse(
                    id=actual["id"], name=actual["name"],
                    is_system=actual["is_system"], status=actual["status"],
                )

            check_system_category_name(connection, category.name, actual["type"])
            row = connection.execute(text("""
                UPDATE qori.categories
                SET name = :name
                WHERE id = :category_id AND user_id = :user_id AND NOT is_system AND status = 'ACTIVE'
                RETURNING id, name, is_system, status
            """), params).mappings().one_or_none()
    except SQLAlchemyError as error:
        raise category_write_error(error) from error

    if row is None:
        raise HTTPException(404, "Categoría propia activa no encontrada.")
    return ManagedCategoryResponse(**row)


# Archiva una categoría propia si no tiene movimientos pendientes.
@router.patch("/categorias/{category_id}/desactivar", status_code=204)
def archive_category(category_id: UUID, user_id: UUID = Depends(require_user_id)):
    params = {"category_id": category_id, "user_id": user_id}
    try:
        with engine.begin() as connection:
            connection.execute(text("SET TRANSACTION ISOLATION LEVEL READ COMMITTED"))
            estado = connection.execute(text("""
                SELECT status FROM qori.categories
                WHERE id = :category_id AND user_id = :user_id AND NOT is_system
                FOR UPDATE
            """), params).scalar_one_or_none()
            if estado is None:
                raise HTTPException(404, "Categoría propia no encontrada.")
            if estado == "ARCHIVED":
                return

            # El registro de movimientos toma FOR SHARE en esta misma fila antes de insertar.
            pendiente = connection.execute(text("""
                SELECT EXISTS (
                    SELECT 1 FROM qori.transactions
                    WHERE category_id = :category_id AND user_id = :user_id AND status = 'PENDING'
                )
            """), params).scalar_one()
            if pendiente:
                raise HTTPException(409, "Resuelve los movimientos pendientes antes de desactivar la categoría.")

            connection.execute(text("""
                UPDATE qori.categories
                SET status = 'ARCHIVED', archived_at = CURRENT_TIMESTAMP
                WHERE id = :category_id AND user_id = :user_id AND NOT is_system
            """), params)
    except SQLAlchemyError as error:
        raise HTTPException(503, "No se pudo desactivar la categoría. Intenta nuevamente.") from error


@router.patch("/categorias/{category_id}/restaurar", response_model=ManagedCategoryResponse)
def restore_category(category_id: UUID, user_id: UUID = Depends(require_user_id)):
    params = {"category_id": category_id, "user_id": user_id}
    try:
        with engine.begin() as connection:
            actual = connection.execute(text("""
                SELECT id, name, type, is_system, status FROM qori.categories
                WHERE id = :category_id AND user_id = :user_id AND NOT is_system
                FOR UPDATE
            """), params).mappings().one_or_none()
            if actual is None:
                raise HTTPException(404, "Categoría propia no encontrada.")
            if actual["status"] == "ACTIVE":
                return ManagedCategoryResponse(**actual)
            check_system_category_name(connection, actual["name"], actual["type"])
            fila = connection.execute(text("""
                UPDATE qori.categories SET status = 'ACTIVE', archived_at = NULL
                WHERE id = :category_id AND user_id = :user_id AND NOT is_system
                RETURNING id, name, is_system, status
            """), params).mappings().one_or_none()
            if fila is None:
                raise HTTPException(404, "Categoría propia no encontrada.")
            return ManagedCategoryResponse(**fila)
    except SQLAlchemyError as error:
        raise category_write_error(error) from error
