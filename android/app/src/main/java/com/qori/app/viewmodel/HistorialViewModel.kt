package com.qori.app.viewmodel

import com.qori.app.data.remote.MENSAJE_SIN_CONEXION
import com.qori.app.data.remote.mensajeErrorRed

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.stream.MalformedJsonException
import com.qori.app.data.model.CategoriaHistorial
import com.qori.app.data.model.CuentaHistorial
import com.qori.app.data.model.CursorHistorial
import com.qori.app.data.model.FiltrosHistorial
import com.qori.app.data.model.MovimientoHistorial
import com.qori.app.repository.HistorialRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException

internal class HistorialViewModel(
    private val repository: HistorialRepository,
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {

    var filtros by mutableStateOf(FiltrosHistorial())
        private set
    private var filtrosAplicados = FiltrosHistorial()

    var movimientos by mutableStateOf<List<MovimientoHistorial>>(emptyList())
        private set
    var cuentas by mutableStateOf<List<CuentaHistorial>>(emptyList())
        private set
    var categorias by mutableStateOf<List<CategoriaHistorial>>(emptyList())
        private set
    var cargando by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var errorFechas by mutableStateOf<String?>(null)
        private set

    var anulando by mutableStateOf(false)
        private set
    var avisoAnulacion by mutableStateOf<String?>(null)
        private set
    var errorAnulacion by mutableStateOf<String?>(null)
        private set

    private var siguiente by mutableStateOf<CursorHistorial?>(null)
    val hayMas: Boolean get() = siguiente != null
    private var consulta: Job? = null

    // Edita filtros y actualiza el estado visible con el resultado o el error.
    fun editarFiltros(nuevos: FiltrosHistorial) {
        if (anulando) return
        filtros = nuevos
        errorFechas = null
    }

    // Aplicar filtros y actualiza el estado visible con el resultado o el error.
    fun aplicarFiltros(token: String) {
        if (anulando) return
        val desde = filtros.desde
        val hasta = filtros.hasta
        if (desde != null && hasta != null && desde > hasta) {
            errorFechas = "La fecha inicial debe ser anterior o igual a la fecha final."
            return
        }
        errorFechas = null
        filtrosAplicados = filtros
        recargar(token)
    }

    // Recargar y actualiza el estado visible con el resultado o el error.
    fun recargar(token: String) = consultar(token, cursor = null)

    // Carga mas y actualiza el estado visible con el resultado o el error.
    fun cargarMas(token: String) {
        if (cargando || anulando) return
        val cursor = siguiente ?: return
        consultar(token, cursor)
    }

    // Anula el movimiento seleccionado y actualiza el historial o el mensaje de error.
    fun anular(token: String, id: String) {
        if (anulando || cargando || movimientos.none { it.id == id && it.permiteCambios }) return
        anulando = true
        avisoAnulacion = null
        errorAnulacion = null

        viewModelScope.launch {
            var actualizar = false
            try {
                repository.anular(token, id)
                ensureActive()
                movimientos = movimientos.map {
                    if (it.id == id) it.copy(status = "CANCELLED", canManage = false) else it
                }
                avisoAnulacion = "Movimiento anulado."
                actualizar = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                errorAnulacion = mensajeAnulacion(e)
            } finally {
                if (isActive) {
                    anulando = false
                    if (actualizar) consultar(token, cursor = null, conservarLista = true)
                }
            }
        }
    }

    // Construye el mensaje para anulación y actualiza el estado visible con el resultado o el error.
    private fun mensajeAnulacion(fallo: Exception): String {
        if (fallo is IOException) {
            return "No se pudo confirmar la anulación. Actualiza el historial o intenta de nuevo."
        }
        if (fallo !is HttpException) return "No se pudo anular el movimiento."
        return when (fallo.code()) {
            401 -> "Tu sesión expiró. Inicia sesión nuevamente."
            404 -> "Movimiento no encontrado."
            409 -> fallo.response()?.errorBody()?.use { cuerpo ->
                runCatching {
                    JsonParser.parseString(cuerpo.string()).asJsonObject.get("detail").asString
                }.getOrNull()
            } ?: "Este movimiento ya no se puede anular."
            422 -> "La anulación dejaría el saldo disponible por debajo de cero."
            else -> "No se pudo anular el movimiento. Intenta nuevamente."
        }
    }

    // Consulta y actualiza el estado visible con el resultado o el error.
    private fun consultar(token: String, cursor: CursorHistorial?, conservarLista: Boolean = false) {
        if (anulando) return
        consulta?.cancel()
        val seleccion = filtrosAplicados
        if (cursor == null && !conservarLista) {
            movimientos = emptyList()
            siguiente = null
        }
        error = null
        cargando = true

        consulta = viewModelScope.launch {
            try {
                val pagina = repository.consultar(token, seleccion, cursor)
                ensureActive()
                pagina.cuentas?.let { cuentas = it }
                pagina.categorias?.let { categorias = it }
                movimientos = if (cursor == null) {
                    pagina.movimientos
                } else {
                    (movimientos + pagina.movimientos).distinctBy { it.id }
                }
                siguiente = pagina.siguiente
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                error = when (e) {
                    is HttpException -> if (e.code() == 422) "Revisa los filtros e inténtalo nuevamente."
                    else mensajeErrorRed(e.code(), "No se pudo consultar el historial. Intenta nuevamente.")
                    is JsonParseException, is MalformedJsonException -> "El servidor devolvió un historial inválido."
                    is IOException -> MENSAJE_SIN_CONEXION
                    else -> "El servidor devolvió datos de historial que no se pudieron leer."
                }
            } finally {
                if (isActive) cargando = false
            }
        }
    }
}
