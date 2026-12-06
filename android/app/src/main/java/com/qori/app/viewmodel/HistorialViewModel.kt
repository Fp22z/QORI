package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import com.qori.app.data.model.CuentaHistorial
import com.qori.app.data.model.CursorHistorial
import com.qori.app.data.model.FiltrosHistorial
import com.qori.app.data.model.MovimientoHistorial
import com.qori.app.repository.HistorialRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException

internal class HistorialViewModel(private val repository: HistorialRepository) : ViewModel() {

    var filtros by mutableStateOf(FiltrosHistorial())
        private set
    private var filtrosAplicados = FiltrosHistorial()

    var movimientos by mutableStateOf<List<MovimientoHistorial>>(emptyList())
        private set
    var cuentas by mutableStateOf<List<CuentaHistorial>>(emptyList())
        private set
    var cargando by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var errorFechas by mutableStateOf<String?>(null)
        private set

    private var siguiente by mutableStateOf<CursorHistorial?>(null)
    val hayMas: Boolean get() = siguiente != null
    private var consulta: Job? = null

    fun editarFiltros(nuevos: FiltrosHistorial) {
        filtros = nuevos
        errorFechas = null
    }

    fun aplicarFiltros(token: String) {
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

    fun recargar(token: String) = consultar(token, cursor = null)

    fun cargarMas(token: String) {
        if (cargando) return
        val cursor = siguiente ?: return
        consultar(token, cursor)
    }

    private fun consultar(token: String, cursor: CursorHistorial?) {
        consulta?.cancel()
        val seleccion = filtrosAplicados
        if (cursor == null) {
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
                    is HttpException -> when (e.code()) {
                        401 -> "Tu sesión expiró. Inicia sesión nuevamente."
                        422 -> "Revisa los filtros e inténtalo nuevamente."
                        else -> "No se pudo consultar el historial. Intenta nuevamente."
                    }
                    is JsonParseException, is MalformedJsonException -> "El servidor devolvió un historial inválido."
                    is IOException -> "No se pudo conectar. Revisa tu conexión e intenta nuevamente."
                    else -> "El servidor devolvió datos de historial que no se pudieron leer."
                }
            } finally {
                if (isActive) cargando = false
            }
        }
    }
}
