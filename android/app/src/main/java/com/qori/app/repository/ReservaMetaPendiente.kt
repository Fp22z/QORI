package com.qori.app.repository

import android.util.AtomicFile
import com.google.gson.Gson
import com.qori.app.data.model.ReservarMetaRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

internal class ReservaMetaPendiente(private val directorio: File, private val titular: UUID) {
    private val gson = Gson()

    // Lee la solicitud de reserva guardada para la meta, si existe.
    suspend fun leer(metaId: String): ReservarMetaRequest? = withContext(Dispatchers.IO) {
        synchronized(bloqueo) { leerArchivo(archivo(metaId)) }
    }

    // Guarda la solicitud original y reutiliza la pendiente para evitar duplicados.
    suspend fun preparar(metaId: String, solicitud: ReservarMetaRequest): ReservarMetaRequest =
        withContext(Dispatchers.IO) {
            synchronized(bloqueo) {
                val archivo = archivo(metaId)
                leerArchivo(archivo) ?: solicitud.also { escribir(archivo, it) }
            }
        }

    // Elimina la reserva pendiente solo si corresponde a la meta y solicitud indicadas.
    suspend fun resolver(metaId: String, solicitud: ReservarMetaRequest) = withContext(Dispatchers.IO) {
        synchronized(bloqueo) {
            val archivo = archivo(metaId)
            if (leerArchivo(archivo) == solicitud) escribir(archivo, null)
        }
    }

    // Obtiene el archivo seguro asociado a la operación pendiente y al usuario indicado.
    private fun archivo(metaId: String): AtomicFile =
        AtomicFile(File(directorio, "reserva-meta-$titular-${UUID.fromString(metaId)}.json"))

    // Lee y decodifica el estado pendiente almacenado en el archivo local.
    private fun leerArchivo(archivo: AtomicFile): ReservarMetaRequest? {
        val texto = try {
            archivo.readFully().decodeToString()
        } catch (e: FileNotFoundException) {
            if (archivo.baseFile.exists()) throw e
            return null
        }
        return try {
            gson.fromJson(texto, ReservarMetaRequest::class.java)?.also {
                UUID.fromString(it.cuentaId)
                UUID.fromString(it.solicitudId)
                require(it.importe.toBigDecimal().signum() > 0)
            }
        } catch (e: RuntimeException) {
            throw IOException("No se pudo leer la reserva pendiente.", e)
        }
    }

    // Escribe de forma atómica la solicitud de reserva pendiente.
    private fun escribir(archivo: AtomicFile, solicitud: ReservarMetaRequest?) {
        val salida = archivo.startWrite()
        try {
            salida.write(gson.toJson(solicitud).encodeToByteArray())
            salida.fd.sync()
            archivo.finishWrite(salida)
        } catch (e: IOException) {
            archivo.failWrite(salida)
            throw e
        }
        if (leerArchivo(archivo) != solicitud) throw IOException("No se pudo guardar la referencia de la reserva.")
    }

    private companion object {
        val bloqueo = Any()
    }
}
