package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.R
import com.qori.app.data.model.FilaReporte
import com.qori.app.data.model.GrupoResumen
import com.qori.app.repository.ReportesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal enum class TipoReporte(val ruta: String, val etiqueta: Int) {
    MOVIMIENTOS("movimientos", R.string.reportes_movimientos),
    PLANIFICACION("planificacion", R.string.reportes_planificacion),
    GRUPO("grupo", R.string.ui_grupos)
}

internal data class ResultadoReporte(
    val tipo: TipoReporte,
    val desde: String,
    val hasta: String,
    val moneda: String,
    val grupo: String?,
    val filas: List<FilaReporte>
)

internal class ReportesViewModel(private val repo: ReportesRepository) : ViewModel() {
    var grupos by mutableStateOf<List<GrupoResumen>>(emptyList())
        private set
    var resultado by mutableStateOf<ResultadoReporte?>(null)
        private set
    var ocupado by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set

    // Carga grupos y actualiza el estado visible con el resultado o el error.
    fun cargarGrupos(token: String) = ejecutar { grupos = repo.grupos(token) }

    // Consulta y actualiza el estado visible con el resultado o el error.
    fun consultar(token: String, tipo: TipoReporte, desde: String, hasta: String, moneda: String, grupo: String?) {
        val inicio = runCatching { LocalDate.parse(desde.trim()) }.getOrNull()
        val fin = runCatching { LocalDate.parse(hasta.trim()) }.getOrNull()
        if (inicio == null || fin == null || fin < inicio || ChronoUnit.DAYS.between(inicio, fin) > 366) {
            error = R.string.reportes_error_fechas
            return
        }
        if (tipo == TipoReporte.GRUPO && grupo == null) {
            error = R.string.reportes_elige_grupo
            return
        }
        ejecutar {
            val filas = repo.consultar(token, tipo.ruta, inicio.toString(), fin.toString(), moneda, grupo)
            resultado = ResultadoReporte(tipo, inicio.toString(), fin.toString(), moneda, grupo, filas)
        }
    }

    // Ejecuta una operación asíncrona y centraliza el manejo de errores del modelo de vista.
    private fun ejecutar(accion: suspend () -> Unit) {
        if (ocupado) return
        ocupado = true
        error = null
        viewModelScope.launch {
            try {
                accion()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: HttpException) {
                error = if (ex.code() == 401) R.string.agenda_sesion else R.string.reportes_error
            } catch (_: Exception) {
                error = R.string.reportes_error
            } finally {
                ocupado = false
            }
        }
    }
}
