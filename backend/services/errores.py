from fastapi import HTTPException


class MovimientoRechazado(Exception):
    # Conserva el estado HTTP y el detalle asociados al rechazo del movimiento.
    def __init__(self, status_code: int, detail: str | dict[str, str]):
        super().__init__(detail)
        self.status_code = status_code
        self.detail = detail


# Construye el error HTTP estructurado para una transferencia rechazada.
def transfer_rejected(status: int, motivo: str, mensaje: str) -> HTTPException:
    return HTTPException(status, {
        "code": "TRANSFERENCIA_RECHAZADA",
        "motivo": motivo,
        "mensaje": mensaje,
    })


# Traduce respuestas de Supabase a errores de sesión o indisponibilidad.
def verificar_respuesta_sesion(estado: int) -> None:
    if estado == 200:
        return
    if estado in (401, 403):
        raise HTTPException(401, "Sesión inválida o expirada.")
    if estado == 429:
        raise HTTPException(429, "Demasiados intentos. Intenta más tarde.")
    # Si Supabase falla, Android puede reintentar con la misma sesión.
    raise HTTPException(502, "No se pudo verificar la sesión. Intenta nuevamente.")
