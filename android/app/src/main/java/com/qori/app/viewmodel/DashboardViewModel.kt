package com.qori.app.viewmodel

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

internal enum class PeriodoDashboard(val etiqueta: String) {
    MES_ACTUAL("Mes actual"), MES_ANTERIOR("Mes anterior"), PERSONALIZADO("Rango personalizado")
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

    fun editarRango(rango: RangoIndicadores) {
        rangoPersonalizado = rango
        errorFechas = null
    }

    fun aplicarRango(token: String) {
        if (rangoPersonalizado.desde > rangoPersonalizado.hasta) {
            errorFechas = "La fecha inicial debe ser anterior o igual a la fecha final."
            return
        }
        errorFechas = null
        consultar(token, rangoPersonalizado)
    }

    fun actualizar(token: String) {
        val rango = if (periodo == PeriodoDashboard.PERSONALIZADO) rangoConsultado else rangoMes(periodo)
        consultar(token, rango)
    }

    private fun rangoMes(seleccion: PeriodoDashboard): RangoIndicadores {
        val actual = YearMonth.from(hoy())
        val mes = if (seleccion == PeriodoDashboard.MES_ANTERIOR) actual.minusMonths(1) else actual
        return RangoIndicadores(mes.atDay(1), mes.atEndOfMonth())
    }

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
                    is HttpException -> when (e.code()) {
                        401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
                        422 -> "Revisa las fechas del periodo."
                        else -> "No se pudieron consultar los indicadores."
                    }
                    is JsonParseException, is MalformedJsonException -> "El servidor devolvió indicadores inválidos."
                    is IOException -> "No hay conexión con el servidor."
                    else -> "No se pudieron leer los indicadores."
                }
            } finally {
                if (isActive) cargando = false
            }
        }
    }
}
