import os

import httpx
from dotenv import load_dotenv
from fastapi import APIRouter, HTTPException
from pydantic import BaseModel, Field

load_dotenv()

router = APIRouter()

SUPABASE_URL = os.getenv("SUPABASE_URL", "").rstrip("/")
SUPABASE_KEY = os.getenv("SUPABASE_PUBLISHABLE_KEY", "")

REDIRECT_RECUPERACION = "com.qori.app://recuperacion"
MENSAJE_ENVIO = "Si el correo está registrado, recibirás un enlace para restablecer tu contraseña."
PKCE = r"^[A-Za-z0-9_-]{43}$"


class SolicitarEnlace(BaseModel):
    correo: str = Field(min_length=3, max_length=254)
    desafio: str = Field(pattern=PKCE)


class RestablecerContrasena(BaseModel):
    codigo: str = Field(min_length=1, max_length=512, pattern=r"^[A-Za-z0-9._~-]+$")
    verificador: str = Field(pattern=PKCE)
    nueva_contrasena: str = Field(min_length=8, max_length=72)


# Comprueba que las credenciales de Supabase estén configuradas.
def validar_configuracion():
    if not SUPABASE_URL or not SUPABASE_KEY:
        raise HTTPException(500, "La autenticación no está configurada.")


# Normaliza el correo y rechaza direcciones con formato inválido.
def validar_correo(correo: str) -> str:
    correo = correo.strip().lower()
    if "@" not in correo or "." not in correo.split("@")[-1]:
        raise HTTPException(400, "Ingrese un correo electrónico válido.")
    return correo


# Solicita a Supabase el envío de un código de recuperación sin revelar si existe el correo.
@router.post("/recuperacion/solicitar")
async def solicitar_enlace(datos: SolicitarEnlace):
    validar_configuracion()
    correo = validar_correo(datos.correo)
    try:
        async with httpx.AsyncClient(timeout=15.0) as client:
            respuesta = await client.post(
                f"{SUPABASE_URL}/auth/v1/recover",
                headers={"apikey": SUPABASE_KEY, "Content-Type": "application/json"},
                params={"redirect_to": REDIRECT_RECUPERACION},
                json={"email": correo, "code_challenge": datos.desafio, "code_challenge_method": "s256"},
            )
    except httpx.RequestError:
        raise HTTPException(502, "No se pudo conectar con Supabase.")

    if respuesta.status_code >= 500:
        raise HTTPException(502, "El servicio de autenticación no está disponible.")
    # Tampoco se propagan límites por destinatario que podrían revelar su existencia.
    return {"estado": "OK", "mensaje": MENSAJE_ENVIO}


# Verifica el código de recuperación y cambia la contraseña en Supabase.
@router.post("/recuperacion/restablecer")
async def restablecer_contrasena(datos: RestablecerContrasena):
    validar_configuracion()
    if not any(c.isdigit() for c in datos.nueva_contrasena) or datos.nueva_contrasena.isalnum():
        raise HTTPException(400, "La contraseña necesita al menos un número y un símbolo.")

    try:
        async with httpx.AsyncClient(timeout=15.0) as client:
            # 1) Supabase comprueba el código y entrega una sesión temporal de recuperación.
            verificacion = await client.post(
                f"{SUPABASE_URL}/auth/v1/token",
                headers={"apikey": SUPABASE_KEY, "Content-Type": "application/json"},
                params={"grant_type": "pkce"},
                json={"auth_code": datos.codigo, "code_verifier": datos.verificador},
            )
            if verificacion.status_code == 429:
                raise HTTPException(429, "Demasiados intentos. Intente más tarde.")
            if verificacion.status_code >= 500:
                raise HTTPException(502, "El servicio de autenticación no está disponible.")
            if verificacion.status_code != 200:
                raise HTTPException(400, "El enlace no es válido, venció o ya se utilizó. Solicita uno nuevo.")
            try:
                sesion_supabase = verificacion.json()
                token = sesion_supabase.get("access_token") if isinstance(sesion_supabase, dict) else None
            except ValueError:
                token = None
            if not isinstance(token, str) or not token:
                raise HTTPException(502, "No se pudo verificar la sesión de recuperación.")
            sesion = {"apikey": SUPABASE_KEY, "Authorization": f"Bearer {token}"}

            # 2) Con esa sesión se guarda la nueva contraseña.
            cambio = await client.put(f"{SUPABASE_URL}/auth/v1/user", headers=sesion,
                                      json={"password": datos.nueva_contrasena})

            # 3) Se cierra la sesión temporal: el usuario entra luego con su nueva contraseña.
            try:
                await client.post(f"{SUPABASE_URL}/auth/v1/logout", headers=sesion, params={"scope": "local"})
            except httpx.RequestError:
                pass
    except httpx.RequestError:
        raise HTTPException(502, "No se pudo conectar con Supabase.")

    if cambio.status_code != 200:
        try:
            codigo_error = cambio.json().get("error_code", "")
        except ValueError:
            codigo_error = ""
        if codigo_error == "same_password":
            raise HTTPException(400, "La nueva contraseña debe ser diferente a la anterior.")
        if codigo_error == "weak_password":
            raise HTTPException(400, "La contraseña es muy débil. Usa letras, números y un símbolo.")
        raise HTTPException(400, "No se pudo cambiar la contraseña. Intenta nuevamente.")

    return {"estado": "OK", "mensaje": "Tu contraseña se actualizó. Ya puedes iniciar sesión."}
