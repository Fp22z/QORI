package com.qori.app.data.remote

// El motivo del servidor nos permite mostrar un aviso en el idioma de la app.
// Extrae del rechazo del servidor un mensaje comprensible para la transferencia.
internal fun mensajeRechazoTransferencia(motivo: String?, mensajeAnterior: String?): String? {
    val motivoEfectivo = motivo ?: when (mensajeAnterior) {
        "El origen y el destino deben ser cuentas diferentes." -> "CUENTAS_IGUALES"
        "Una de las cuentas activas no está disponible." -> "CUENTA_NO_DISPONIBLE"
        "Las cuentas deben tener la misma moneda." -> "MONEDAS_DISTINTAS"
        "La transferencia no puede ser anterior a la apertura de las cuentas." -> "FECHA_INVALIDA"
        "No hay saldo.",
        "El importe supera el saldo disponible de la cuenta de origen." -> "SALDO_INSUFICIENTE"
        else -> null
    }
    return when (motivoEfectivo) {
        "CUENTAS_IGUALES" -> "Selecciona dos cuentas distintas."
        "CUENTA_NO_DISPONIBLE" -> "La cuenta ya no está disponible."
        "MONEDAS_DISTINTAS" -> "Las cuentas deben tener la misma moneda."
        "FECHA_INVALIDA" -> "Selecciona una fecha válida."
        "SALDO_INSUFICIENTE" -> "El saldo disponible no alcanza. Reduce el importe o elige otra cuenta."
        else -> null
    }
}

internal const val MENSAJE_SIN_CONEXION = "No hay conexión con el servidor. Intenta nuevamente."

// Convierte códigos HTTP y errores de conectividad en mensajes de interfaz.
internal fun mensajeErrorRed(codigo: Int, mensaje: String): String = when (codigo) {
    401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
    429 -> "Demasiados intentos. Espera un momento y vuelve a intentarlo."
    502, 503, 504 -> "El servicio no está disponible. Intenta nuevamente."
    else -> mensaje
}
