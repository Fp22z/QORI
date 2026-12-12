package com.qori.app.repository

import android.util.AtomicFile
import com.google.gson.Gson
import com.qori.app.data.model.TransferRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

internal interface TransferPendingStore {
    // Define cómo recuperar la solicitud de transferencia pendiente, si existe.
    suspend fun leer(): TransferRequest?
    // Define cómo conservar la solicitud original para prevenir envíos duplicados.
    suspend fun preparar(solicitud: TransferRequest): Pair<TransferRequest, Boolean>
    // Define cómo eliminar la solicitud pendiente tras resolver su resultado.
    suspend fun resolver(requestId: String): Boolean
}

internal class TransferenciaPendiente(directorio: File, titular: UUID) : TransferPendingStore {
    private val archivo = AtomicFile(File(directorio, "confirmacion-TRANSFERENCIA-$titular.json"))
    private val gson = Gson()

    // Lee de forma sincronizada la solicitud de transferencia guardada.
    override suspend fun leer(): TransferRequest? = withContext(Dispatchers.IO) {
        synchronized(bloqueo) { leerArchivo() }
    }

    // Escribe antes del POST. Un archivo existente siempre se considera un intento incierto.
    // Persiste la solicitud original y detecta si debe reutilizarse un intento incierto.
    override suspend fun preparar(solicitud: TransferRequest): Pair<TransferRequest, Boolean> =
        withContext(Dispatchers.IO) {
            synchronized(bloqueo) {
                val anterior = leerArchivo()
                if (anterior != null) anterior to false
                else {
                    escribir(solicitud)
                    solicitud to true
                }
            }
        }

    // Elimina la solicitud pendiente solo cuando coincide el identificador.
    override suspend fun resolver(requestId: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(bloqueo) {
            if (leerArchivo()?.requestId != requestId) return@synchronized false
            escribir(null)
            true
        }
    }

    // Lee y decodifica el estado pendiente almacenado en el archivo local.
    private fun leerArchivo(): TransferRequest? {
        val texto = try {
            archivo.readFully().decodeToString()
        } catch (e: FileNotFoundException) {
            if (archivo.baseFile.exists()) throw e
            return null
        }
        try {
            if (texto == "null") return null
            return requireNotNull(gson.fromJson(texto, TransferRequest::class.java)).also {
                UUID.fromString(it.requestId)
                UUID.fromString(it.origin)
                UUID.fromString(it.target)
                require(it.amount.toBigDecimal().signum() > 0)
            }
        } catch (e: RuntimeException) {
            throw IOException("No se pudo leer la transferencia pendiente.", e)
        }
    }

    // Serializa y guarda la solicitud pendiente de forma atómica.
    private fun escribir(solicitud: TransferRequest?) {
        val salida = archivo.startWrite()
        try {
            salida.write(gson.toJson(solicitud).encodeToByteArray())
            salida.fd.sync()
            archivo.finishWrite(salida)
        } catch (e: IOException) {
            archivo.failWrite(salida)
            throw e
        }
        if (leerArchivo() != solicitud) throw IOException("No se pudo guardar la transferencia pendiente.")
    }

    private companion object {
        val bloqueo = Any()
    }
}
