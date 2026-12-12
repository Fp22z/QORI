from uuid import UUID

from fastapi import HTTPException
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from database import engine


# Obtiene el nombre e idioma del perfil activo o usa los metadatos de registro.
def consultar_perfil_publico(usuario: dict) -> tuple[str, str]:
    if usuario.get("id"):
        try:
            with engine.connect() as connection:
                perfil = connection.execute(text("""
                    SELECT display_name, preferred_language FROM qori.profiles
                    WHERE user_id = :user_id AND status = 'ACTIVE'
                """), {"user_id": UUID(usuario["id"])}).one_or_none()
        except SQLAlchemyError as error:
            raise HTTPException(503, "No se pudo consultar el perfil. Intenta nuevamente.") from error
        if perfil is not None:
            return perfil.display_name, perfil.preferred_language

    # Usamos el nombre del registro si el perfil todavía no existe.
    return (usuario.get("user_metadata") or {}).get("display_name", ""), "es"
