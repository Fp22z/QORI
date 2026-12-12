package com.qori.app.viewmodel

import com.qori.app.data.remote.mensajeRechazoTransferencia

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParser
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.TransferRequest
import com.qori.app.repository.TransferPendingStore
import com.qori.app.repository.TransferRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.Response
import java.util.UUID

internal class TransferViewModel(
    private val repository: TransferRepository,
    private val almacen: TransferPendingStore,
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {
    var cuentas by mutableStateOf<List<AccountResponse>>(emptyList())
        private set
    var pendiente by mutableStateOf<TransferRequest?>(null)
        private set
    var ocupado by mutableStateOf(false)
        private set
    var guardado by mutableStateOf(false)
        private set
    var comprobado by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    // Carga los datos del dominio y publica el resultado o el error de consulta en el estado de pantalla.
    fun cargar(token: String) = operar {
        comprobado = false
        val recuperada = almacen.leer()
        ensureActive()
        pendiente = recuperada
        comprobado = true
        val respuesta = repository.cuentas(token)
        ensureActive()
        cuentas = respuesta.body().orEmpty()
        if (!respuesta.isSuccessful) error = mensaje(respuesta, "No se pudieron consultar las cuentas.")
    }

    // Transferir y actualiza el estado visible con el resultado o el error.
    fun transferir(token: String, origin: String?, target: String?, importe: String, concepto: String) {
        if (ocupado || guardado || !comprobado || pendiente != null) return
        val origen = cuentas.firstOrNull { it.id == origin }
        val destino = cuentas.firstOrNull { it.id == target }
        val cantidad = importe.trim().replace(',', '.')
        val descripcion = concepto.trim()
        error = when {
            origen == null || destino == null || origen.id == destino.id -> "Selecciona dos cuentas distintas."
            origen.currency != destino.currency -> "Las cuentas deben tener la misma moneda."
            !cantidad.matches(Regex("[0-9]{1,17}([.][0-9]{1,2})?")) ||
                cantidad.toBigDecimal().signum() <= 0 -> "Ingresa un importe positivo con hasta dos decimales."
            descripcion.codePointCount(0, descripcion.length) > 250 -> "El concepto admite hasta 250 caracteres."
            else -> null
        }
        if (error != null || origen == null || destino == null) return
        val solicitud = TransferRequest(origen.id, destino.id, cantidad, descripcion.ifBlank { null }, UUID.randomUUID().toString())
        operar { enviar(token, solicitud) }
    }

    // Reintenta el envío pendiente y actualiza su resultado sin crear otra solicitud.
    fun reintentar(token: String) {
        val actual = pendiente ?: return
        operar { enviar(token, actual) }
    }

    // Verifica y actualiza el estado visible con el resultado o el error.
    fun verificar(token: String) {
        val actual = pendiente ?: return
        operar {
            val respuesta = repository.verificar(token, actual.requestId)
            ensureActive()
            val confirmacion = respuesta.body()
            if (respuesta.isSuccessful && confirmacion?.resultado == "REGISTRADO" &&
                confirmacion.estado == "CONFIRMED" && esUuid(confirmacion.id)
            ) {
                finalizar(actual)
            } else {
                error = mensaje(respuesta, "La transferencia aún no está confirmada. Se conservaron sus datos.")
            }
        }
    }

    // Persiste y envía la solicitud original, conservándola si el resultado queda incierto.
    private suspend fun CoroutineScope.enviar(token: String, solicitud: TransferRequest) {
        val (persistida, primerIntento) = almacen.preparar(solicitud)
        ensureActive()
        pendiente = persistida
        if (persistida != solicitud) {
            error = "Verifica o reintenta la transferencia pendiente antes de iniciar otra."
            return
        }

        val respuesta = repository.transferir(token, persistida)
        ensureActive()
        if (respuesta.isSuccessful && esUuid(respuesta.body()?.id)) {
            finalizar(persistida)
            return
        }

        val detalle = respuesta.errorBody()?.use { cuerpo ->
            runCatching { JsonParser.parseString(cuerpo.string()).asJsonObject.getAsJsonObject("detail") }.getOrNull()
        }
        val codigo = detalle?.get("code")?.takeIf { it.isJsonPrimitive }?.asString
        if (primerIntento && respuesta.code() in listOf(404, 422) && codigo == "TRANSFERENCIA_RECHAZADA") {
            val resuelta = almacen.resolver(persistida.requestId)
            ensureActive()
            if (resuelta) pendiente = null
        }
        val motivo = detalle?.get("motivo")?.takeIf { it.isJsonPrimitive }?.asString
        val mensajeAnterior = detalle?.get("mensaje")?.takeIf { it.isJsonPrimitive }?.asString
        val aviso = mensajeRechazoTransferencia(motivo, mensajeAnterior)
        error = when {
            aviso != null && pendiente != null ->
                "La transferencia aún no está confirmada. Se conservaron sus datos."
            aviso != null -> aviso
            else -> mensaje(respuesta, "No se pudo confirmar la transferencia. Verifica su estado o vuelve a intentarlo.")
        }
    }

    // Elimina la solicitud pendiente al confirmar el envío o restaura el estado si cambió.
    private suspend fun CoroutineScope.finalizar(solicitud: TransferRequest) {
        val resuelta = almacen.resolver(solicitud.requestId)
        ensureActive()
        if (resuelta) {
            pendiente = null
            guardado = true
        } else {
            val vigente = almacen.leer()
            ensureActive()
            pendiente = vigente
            error = "La confirmación guardada cambió. Verifica su estado."
        }
    }

    // Devuelve el aviso de sesión expirada para 401 o el mensaje alternativo recibido.
    private fun mensaje(respuesta: Response<*>, defecto: String): String =
        if (respuesta.code() == 401) "Tu sesión expiró. Vuelve a iniciar sesión." else defecto

    // Comprueba que el identificador de la respuesta tenga formato UUID.
    private fun esUuid(valor: String?): Boolean =
        valor != null && runCatching { UUID.fromString(valor).toString().equals(valor, ignoreCase = true) }.getOrDefault(false)

    // Ejecuta una operación asíncrona y actualiza el estado de la transferencia.
    private fun operar(accion: suspend CoroutineScope.() -> Unit) {
        if (ocupado || guardado) return
        ocupado = true
        error = null
        viewModelScope.launch {
            try {
                accion()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                // Si falló el almacenamiento antes de devolver el pendiente, obliga a leerlo otra vez.
                if (pendiente == null) comprobado = false
                error = if (pendiente == null) "No se pudo completar la consulta. Vuelve a cargar las cuentas."
                    else "No se pudo confirmar la transferencia. Verifica su estado o vuelve a intentarlo."
            } finally {
                if (isActive) ocupado = false
            }
        }
    }
}
