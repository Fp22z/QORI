package com.qori.app.viewmodel

import com.qori.app.data.remote.MENSAJE_SIN_CONEXION
import com.qori.app.data.remote.mensajeErrorRed

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import com.qori.app.data.model.IndicadorMoneda
import com.qori.app.data.model.RangoIndicadores
import com.qori.app.repository.IndicadoresRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal enum class PeriodoDashboard {
    MES_ACTUAL, MES_ANTERIOR, PERSONALIZADO
}

internal class DashboardViewModel(
    private val repository: IndicadoresRepository,
    private val hoy: () -> LocalDate = { LocalDate.now(ZoneId.of("America/Lima")) },
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {
    var periodo by mutableStateOf(PeriodoDashboard.MES_ACTUAL)
        private set
    var rangoConsultado by mutableStateOf(rangoMes(PeriodoDashboard.MES_ACTUAL))
        private set
    var rangoPersonalizado by mutableStateOf(rangoConsultado)
        private set
    var indicadores by mutableStateOf<List<IndicadorMoneda>?>(null)
        private set
    var cargando by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var errorFechas by mutableStateOf<String?>(null)
        private set
    private var consulta: Job? = null

    // Selecciona y actualiza el estado visible con el resultado o el error.
    fun seleccionar(token: String, seleccion: PeriodoDashboard) {
        if (periodo == seleccion) return
        periodo = seleccion
        errorFechas = null
        if (seleccion == PeriodoDashboard.PERSONALIZADO) {
            rangoPersonalizado = rangoConsultado
        } else {
            actualizar(token)
        }
    }

    // Edita rango y actualiza el estado visible con el resultado o el error.
    fun editarRango(rango: RangoIndicadores) {
        rangoPersonalizado = rango
        errorFechas = null
    }

    // Aplicar rango y actualiza el estado visible con el resultado o el error.
    fun aplicarRango(token: String) {
        if (rangoPersonalizado.desde > rangoPersonalizado.hasta) {
            errorFechas = "La fecha inicial debe ser anterior o igual a la fecha final."
            return
        }
        errorFechas = null
        consultar(token, rangoPersonalizado)
    }

    // Actualiza y actualiza el estado visible con el resultado o el error.
    fun actualizar(token: String) {
        val rango = if (periodo == PeriodoDashboard.PERSONALIZADO) rangoConsultado else rangoMes(periodo)
        consultar(token, rango)
    }

    // Calcula el rango de mes y actualiza el estado visible con el resultado o el error.
    private fun rangoMes(seleccion: PeriodoDashboard): RangoIndicadores {
        val actual = YearMonth.from(hoy())
        val mes = if (seleccion == PeriodoDashboard.MES_ANTERIOR) actual.minusMonths(1) else actual
        return RangoIndicadores(mes.atDay(1), mes.atEndOfMonth())
    }

    // Consulta y actualiza el estado visible con el resultado o el error.
    private fun consultar(token: String, rango: RangoIndicadores) {
        consulta?.cancel()
        rangoConsultado = rango
        indicadores = null
        cargando = true
        error = null
        consulta = viewModelScope.launch {
            try {
                val datos = repository.consultar(token, rango)
                ensureActive()
                indicadores = datos.indicadores
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                error = when (e) {
                    is HttpException -> if (e.code() == 422) "Revisa las fechas del periodo."
                    else mensajeErrorRed(e.code(), "No se pudieron consultar los indicadores.")
                    is JsonParseException, is MalformedJsonException -> "El servidor devolvió indicadores inválidos."
                    is IOException -> MENSAJE_SIN_CONEXION
                    else -> "No se pudieron leer los indicadores."
                }
            } finally {
                if (isActive) cargando = false
            }
        }
    }
}
