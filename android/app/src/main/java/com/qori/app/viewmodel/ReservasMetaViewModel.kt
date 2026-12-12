package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParser
import com.qori.app.data.model.AccountBalance
import com.qori.app.data.model.MetaResponse
import com.qori.app.data.model.ReservarMetaRequest
import com.qori.app.data.remote.mensajeErrorRed
import com.qori.app.repository.MetasRepository
import com.qori.app.repository.ReservaMetaPendiente
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID

// "HU 25 aquí empieza"
internal class ReservasMetaViewModel(
    private val repositorio: MetasRepository,
    private val almacen: ReservaMetaPendiente
) : ViewModel() {
    var cuentas by mutableStateOf<List<AccountBalance>?>(null)
        private set
    var cuentaId by mutableStateOf<String?>(null)
        private set
    var pendiente by mutableStateOf<ReservarMetaRequest?>(null)
        private set
    var errorCarga by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var guardando by mutableStateOf(false)
        private set
    var exito by mutableStateOf(false)
        private set

    private var carga: Job? = null
    private var metaAbierta: String? = null

    // Abre y actualiza el estado visible con el resultado o el error.
    fun abrir(token: String, meta: MetaResponse) {
        carga?.cancel()
        if (metaAbierta != meta.id) {
            metaAbierta = meta.id
            cuentaId = null
            cuentas = null
            pendiente = null
            error = null
            exito = false
        }
        errorCarga = null
        carga = viewModelScope.launch {
            try {
                val guardada = almacen.leer(meta.id)
                ensureActive()
                pendiente = guardada
                if (guardada != null) cuentaId = guardada.cuentaId
                cargarCuentas(token, meta.moneda)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                errorCarga = "No se pudieron cargar las cuentas de la meta."
            }
        }
    }

    // Cierra y actualiza el estado visible con el resultado o el error.
    fun cerrar() {
        carga?.cancel()
        metaAbierta = null
        cuentas = null
        cuentaId = null
        pendiente = null
        errorCarga = null
        error = null
        exito = false
    }

    // Selecciona cuenta y actualiza el estado visible con el resultado o el error.
    fun seleccionarCuenta(id: String) {
        cuentaId = id
        error = null
    }

    // Limpia error y actualiza el estado visible con el resultado o el error.
    fun limpiarError() {
        error = null
    }

    // Reserva y actualiza el estado visible con el resultado o el error.
    fun reservar(token: String, meta: MetaResponse, textoImporte: String) {
        if (guardando || metaAbierta != meta.id) return
        val solicitud = pendiente ?: prepararNueva(textoImporte) ?: return
        guardando = true
        error = null
        exito = false
        viewModelScope.launch {
            var guardada: ReservarMetaRequest? = null
            try {
                guardada = almacen.preparar(meta.id, solicitud)
                pendiente = guardada
                val resultado = repositorio.reservar(token, meta.id, guardada)
                UUID.fromString(resultado.id)
                require(resultado.metaId == meta.id && resultado.cuentaId == guardada.cuentaId)
                require(resultado.importe.compareTo(guardada.importe.toBigDecimal()) == 0)
                almacen.resolver(meta.id, guardada)
                ensureActive()
                pendiente = null
                exito = true
                abrir(token, meta)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                try {
                    mostrarRechazo(meta.id, guardada, e)
                } catch (_: IOException) {
                    error = "No se pudo actualizar la reserva pendiente."
                }
            } catch (_: Exception) {
                ensureActive()
                error = if (guardada == null) "No se pudo guardar la referencia de la reserva."
                else "No se pudo confirmar la reserva. Reintenta con los mismos datos."
            } finally {
                guardando = false
            }
        }
    }

    // Prepara nueva y actualiza el estado visible con el resultado o el error.
    private fun prepararNueva(textoImporte: String): ReservarMetaRequest? {
        val cuenta = cuentas?.find { it.id == cuentaId }
        val importe = normalizarImporteMovimiento(textoImporte)
        error = if (cuenta == null) "Selecciona una cuenta." else errorImporteMovimiento(importe)
        if (error != null || cuenta == null) return null
        return ReservarMetaRequest(cuenta.id, importe.toBigDecimal().setScale(2).toPlainString(), UUID.randomUUID().toString())
    }

    // Carga cuentas y actualiza el estado visible con el resultado o el error.
    private suspend fun cargarCuentas(token: String, moneda: String) {
        val lista = repositorio.saldosParaReserva(token).filter { it.currency == moneda }
        lista.forEach {
            UUID.fromString(it.id)
            it.availableBalance.toBigDecimal()
            it.registeredBalance.toBigDecimal()
            it.reservedBalance.toBigDecimal()
        }
        currentCoroutineContext().ensureActive()
        cuentas = lista
    }

    // Mostrar rechazo y actualiza el estado visible con el resultado o el error.
    private suspend fun mostrarRechazo(metaId: String, solicitud: ReservarMetaRequest?, fallo: HttpException) {
        val codigo = fallo.response()?.errorBody()?.use { cuerpo ->
            runCatching {
                JsonParser.parseString(cuerpo.string()).asJsonObject.getAsJsonObject("detail").get("code").asString
            }.getOrNull()
        }
        val aviso = when (codigo) {
            "CUENTA_NO_DISPONIBLE" -> "La cuenta activa ya no está disponible."
            "META_NO_DISPONIBLE" -> "La meta ya no está disponible para reservar."
            "MONEDAS_DISTINTAS" -> "La moneda debe coincidir con la de la cuenta."
            "RESERVA_FECHA_INVALIDA" -> "La cuenta todavía no está disponible para reservar."
            "SALDO_INSUFICIENTE" -> "El saldo disponible no alcanza. Reduce el importe o elige otra cuenta."
            "RESERVA_REFERENCIA_USADA" -> "Esta referencia de reserva ya se usó con otros datos."
            else -> null
        }
        // Si el servidor rechazó la operación, podemos corregir los datos y enviar otra reserva.
        if (aviso != null && fallo.code() in listOf(404, 409, 422) && solicitud != null) {
            almacen.resolver(metaId, solicitud)
            pendiente = null
        }
        error = aviso ?: mensajeErrorRed(fallo.code(), "No se pudo confirmar la reserva. Reintenta con los mismos datos.")
    }
}
