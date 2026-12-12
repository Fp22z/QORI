package com.qori.app.viewmodel

import com.google.gson.JsonParseException
import com.qori.app.data.model.ConfirmacionResponse
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.Response
import java.io.IOException
import java.util.UUID

// Construye el mensaje visible a partir del resultado de verificación.
internal fun mensajeDeVerificacion(
    respuesta: Response<ConfirmacionResponse>,
    tipoEsperado: String
): String? {
    if (respuesta.code() != 200) {
        return when (respuesta.code()) {
            401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
            404 -> "La consulta de estado no está disponible. La confirmación sigue pendiente."
            else -> "No se pudo verificar el movimiento. Intenta nuevamente."
        }
    }

    val confirmacion = respuesta.body()
    val respuestaInvalida = "No se pudo validar la respuesta del servidor. La confirmación sigue pendiente."
    if (confirmacion == null) return respuestaInvalida
    if (confirmacion.resultado == "INDETERMINADO") {
        return "Todavía no se puede confirmar el movimiento. Puedes verificarlo nuevamente más adelante."
    }

    val id = confirmacion.id
    val idValido = id != null && runCatching {
        UUID.fromString(id).toString().equals(id, ignoreCase = true)
    }.getOrDefault(false)
    if (confirmacion.resultado != "REGISTRADO" || confirmacion.tipo != tipoEsperado || !idValido) {
        return respuestaInvalida
    }

    return when (confirmacion.estado) {
        "CONFIRMED" -> null
        "PENDING" -> "El movimiento está pendiente en el servidor. Puedes verificarlo más adelante."
        "CANCELLED" -> "El movimiento figura como cancelado en el servidor. La confirmación local se conserva."
        else -> respuestaInvalida
    }
}

internal data class ResultadoVerificacion(val confirmada: Boolean, val mensaje: String = "")

// Comprueba el estado de una operación pendiente sin reenviar la solicitud.
internal suspend fun verificarPendiente(
    requestId: String,
    tipoEsperado: String,
    consultar: suspend (String) -> Response<ConfirmacionResponse>,
    sigueVigente: (String) -> Boolean,
    resolver: suspend (String) -> Boolean
): ResultadoVerificacion? {
    val resultado = try {
        val respuesta = consultar(requestId)
        currentCoroutineContext().ensureActive()
        if (!sigueVigente(requestId)) return null

        val mensaje = mensajeDeVerificacion(respuesta, tipoEsperado)
        if (mensaje != null) {
            ResultadoVerificacion(confirmada = false, mensaje = mensaje)
        } else {
            resolverConfirmacion(requestId, resolver)
        }
    } catch (_: IOException) {
        ResultadoVerificacion(false, "No hay conexión con el servidor. La confirmación sigue pendiente.")
    } catch (_: JsonParseException) {
        ResultadoVerificacion(false, "No se pudo leer el estado. La confirmación sigue pendiente.")
    }

    currentCoroutineContext().ensureActive()
    return resultado.takeIf { sigueVigente(requestId) }
}

// Resuelve la confirmación pendiente y actualiza el estado persistido.
private suspend fun resolverConfirmacion(
    requestId: String,
    resolver: suspend (String) -> Boolean
): ResultadoVerificacion {
    return try {
        if (resolver(requestId)) {
            ResultadoVerificacion(confirmada = true)
        } else {
            ResultadoVerificacion(
                false, "La confirmación cambió. Vuelve a abrir la pantalla para revisar el pendiente."
            )
        }
    } catch (_: IOException) {
        ResultadoVerificacion(
            false, "El movimiento está confirmado, pero no se pudo actualizar el pendiente local."
        )
    }
}
