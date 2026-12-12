package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.CrearMetaRequest
import com.qori.app.data.model.EditarMetaRequest
import com.qori.app.data.model.MetaResponse
import com.qori.app.data.remote.MENSAJE_SIN_CONEXION
import com.qori.app.data.remote.mensajeErrorRed
import com.qori.app.repository.MetasRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID

// "HU 24 aquí empieza"
internal class MetasViewModel(private val repositorio: MetasRepository) : ViewModel() {
    var metas by mutableStateOf<List<MetaResponse>?>(null)
        private set
    var errorLista by mutableStateOf<String?>(null)
        private set
    var errorFormulario by mutableStateOf<String?>(null)
        private set
    var guardando by mutableStateOf(false)
        private set
    var guardado by mutableStateOf(false)
        private set

    private var carga: Job? = null
    private var creacionAnterior: CrearMetaRequest? = null

    // Carga los datos del dominio y publica el resultado o el error de consulta en el estado de pantalla.
    fun cargar(token: String) {
        carga?.cancel()
        errorLista = null
        metas = null
        carga = viewModelScope.launch {
            try {
                val lista = repositorio.consultar(token)
                lista.forEach(::validarMeta)
                metas = lista
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorLista = mensaje(e, "No se pudieron consultar las metas.")
            }
        }
    }

    // Guarda y actualiza el estado visible con el resultado o el error.
    fun guardar(token: String, anterior: MetaResponse?, nombre: String, importe: String, moneda: String) {
        if (guardando || guardado) return

        val nombreLimpio = nombre.trim()
        val objetivo = normalizarImporteMovimiento(importe)
        errorFormulario = when {
            nombreLimpio.isEmpty() -> "Ingresa el nombre."
            nombreLimpio.codePointCount(0, nombreLimpio.length) > 120 -> "El nombre admite hasta 120 caracteres."
            moneda != "PEN" && moneda != "USD" -> "Selecciona PEN o USD."
            else -> errorImporteMovimiento(objetivo)
        }
        if (errorFormulario != null) return

        val objetivoCanonico = objetivo.toBigDecimal().setScale(2).toPlainString()
        guardando = true
        viewModelScope.launch {
            try {
                val meta = if (anterior == null) {
                    val repetida = creacionAnterior?.takeIf {
                        it.nombre == nombreLimpio && it.objetivo == objetivoCanonico && it.moneda == moneda
                    }
                    val datos = repetida ?: CrearMetaRequest(nombreLimpio, objetivoCanonico, moneda, UUID.randomUUID().toString())
                    // Conservamos la referencia si se pierde la respuesta al crear la meta.
                    creacionAnterior = datos
                    repositorio.crear(token, datos).also { require(it.id == datos.solicitudId) }
                } else {
                    repositorio.editar(token, anterior.id, EditarMetaRequest(nombreLimpio, objetivoCanonico))
                }
                validarMeta(meta)
                require(meta.moneda == moneda && (anterior == null || meta.id == anterior.id))
                require(meta.nombre == nombreLimpio && meta.objetivo.compareTo(objetivoCanonico.toBigDecimal()) == 0)
                ensureActive()
                if (anterior == null) creacionAnterior = null
                guardado = true
                cargar(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorFormulario = mensaje(e, "No se pudo guardar la meta. Intenta nuevamente.")
            } finally {
                guardando = false
            }
        }
    }

    // Limpia error formulario y actualiza el estado visible con el resultado o el error.
    fun limpiarErrorFormulario() {
        errorFormulario = null
    }

    // Consume guardado y actualiza el estado visible con el resultado o el error.
    fun consumirGuardado() {
        guardado = false
    }

    // Valida meta y actualiza el estado visible con el resultado o el error.
    private fun validarMeta(meta: MetaResponse) {
        UUID.fromString(meta.id)
        require(meta.nombre.isNotBlank() && meta.objetivo.signum() > 0)
        require(meta.moneda == "PEN" || meta.moneda == "USD")
        require(meta.estado in listOf("ACTIVE", "PAUSED", "COMPLETED", "CANCELLED"))
        require((meta.reservado?.signum() ?: 0) >= 0 && (meta.porcentaje?.signum() ?: 0) >= 0)
    }

    // Construye el mensaje para y actualiza el estado visible con el resultado o el error.
    private fun mensaje(error: Exception, defecto: String): String = when (error) {
        is HttpException -> when (error.code()) {
            404 -> "La meta ya no está disponible para editar."
            422 -> "Revisa el nombre, el objetivo y la moneda de la meta."
            else -> mensajeErrorRed(error.code(), defecto)
        }
        is IOException -> MENSAJE_SIN_CONEXION
        else -> defecto
    }
}
