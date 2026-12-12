package com.qori.app.repository

import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import retrofit2.Response
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID

enum class EstadoEnvio {
    SIN_ENVIAR,
    PRIMER_ENVIO,
    REINTENTO
}

data class ConfirmacionPendiente(
    val accountId: String,
    val categoryId: String,
    val date: String,
    val amount: String,
    val requestId: String,
    val estadoEnvio: EstadoEnvio = EstadoEnvio.SIN_ENVIAR
)

class ConfirmacionesPendientes(directorio: File, usuarioId: UUID, tipo: Tipo) {

    enum class Tipo { INGRESO, GASTO }

    private val archivo = AtomicFile(File(directorio, "confirmacion-${tipo.name}-$usuarioId.json"))

    // Lee de forma sincronizada la confirmación pendiente guardada para el usuario.
    suspend fun leer(): ConfirmacionPendiente? = withContext(Dispatchers.IO) {
        synchronized(accesoArchivos) { leerArchivo() }
    }

    // Guarda la confirmación solo si aún no hay otra solicitud pendiente.
    suspend fun guardarSiNoExiste(confirmacion: ConfirmacionPendiente): ConfirmacionPendiente =
        withContext(Dispatchers.IO) {
            synchronized(accesoArchivos) {
                leerArchivo() ?: confirmacion.also { escribirArchivo(it) }
            }
        }

    // Marca la solicitud como primer envío o reintento sin alterar otra solicitud.
    suspend fun marcarEnvio(requestId: String): ConfirmacionPendiente? = withContext(Dispatchers.IO) {
        synchronized(accesoArchivos) {
            val actual = leerArchivo()
            if (actual?.requestId != requestId) return@synchronized null

            val estado = if (actual.estadoEnvio == EstadoEnvio.SIN_ENVIAR) {
                EstadoEnvio.PRIMER_ENVIO
            } else {
                EstadoEnvio.REINTENTO
            }
            actual.copy(estadoEnvio = estado).also {
                if (it != actual) escribirArchivo(it)
            }
        }
    }

    // Elimina la confirmación solo si coincide el identificador y el estado admitido.
    suspend fun resolver(requestId: String, soloPrimerEnvio: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            synchronized(accesoArchivos) {
                val actual = leerArchivo()
                if (actual?.requestId != requestId) return@synchronized false
                if (soloPrimerEnvio && actual.estadoEnvio != EstadoEnvio.PRIMER_ENVIO) {
                    return@synchronized false
                }

                escribirArchivo(null)
                true
            }
        }

    // Lee y decodifica el estado pendiente almacenado en el archivo local.
    private fun leerArchivo(): ConfirmacionPendiente? {
        val contenido = try {
            archivo.readFully().decodeToString()
        } catch (e: FileNotFoundException) {
            if (archivo.baseFile.exists()) throw e
            return null
        }

        try {
            val datos = JSONObject(contenido)
            if (datos.length() == 0) return null

            val fecha = datos.getString("date")
            LocalDate.parse(fecha)
            return ConfirmacionPendiente(
                datos.getString("accountId"),
                datos.getString("categoryId"),
                fecha,
                datos.getString("amount"),
                datos.getString("requestId"),
                EstadoEnvio.entries.firstOrNull { it.name == datos.optString("estadoEnvio") }
                    ?: EstadoEnvio.REINTENTO
            )
        } catch (e: JSONException) {
            throw IOException("No se pudo leer la confirmación pendiente.", e)
        } catch (e: DateTimeParseException) {
            throw IOException("No se pudo leer la fecha de la confirmación.", e)
        }
    }

    // Serializa y guarda el estado pendiente en el archivo local.
    private fun escribirArchivo(confirmacion: ConfirmacionPendiente?) {
        val datos = JSONObject()
        if (confirmacion != null) {
            datos.put("accountId", confirmacion.accountId)
            datos.put("categoryId", confirmacion.categoryId)
            datos.put("date", confirmacion.date)
            datos.put("amount", confirmacion.amount)
            datos.put("requestId", confirmacion.requestId)
            datos.put("estadoEnvio", confirmacion.estadoEnvio.name)
        }

        val salida = archivo.startWrite()
        try {
            salida.write(datos.toString().encodeToByteArray())
            salida.fd.sync()
            archivo.finishWrite(salida)
        } catch (e: IOException) {
            archivo.failWrite(salida)
            throw e
        }
        if (leerArchivo() != confirmacion) {
            throw IOException("No se pudo guardar la confirmación pendiente.")
        }
    }

    companion object {
        private val accesoArchivos = Any()
    }
}

// Lee el cuerpo de rechazo del servidor para extraer el motivo de la operación.
internal fun leerCuerpoRechazo(respuesta: Response<*>): JSONObject? {
    if (respuesta.code() != 404 && respuesta.code() != 422) return null

    val cuerpo = respuesta.errorBody()?.use { it.string() } ?: return null
    return try {
        JSONObject(cuerpo)
    } catch (_: JSONException) {
        null
    }
}

// Determina si la respuesta corresponde a un rechazo definitivo de la operación.
internal fun esRechazoDefinitivo(respuesta: Response<*>): Boolean =
    esRechazoDefinitivo(respuesta.code(), leerCuerpoRechazo(respuesta))

// Estos rechazos de FastAPI ocurren después de comprobar el request_id y antes de insertar.
// Determina si la respuesta corresponde a un rechazo definitivo de la operación.
internal fun esRechazoDefinitivo(codigo: Int, cuerpo: JSONObject?): Boolean {
    val detalle = cuerpo?.opt("detail") as? String ?: return false
    return when (codigo) {
        404 -> detalle == "Cuenta activa no disponible."
        422 -> detalle in listOf(
            "El ingreso no puede ser anterior a la apertura de la cuenta.",
            "El gasto no puede ser anterior a la apertura de la cuenta.",
            "Selecciona una categoría de ingreso válida.",
            "Selecciona una categoría de gasto válida."
        )
        else -> false
    }
}
