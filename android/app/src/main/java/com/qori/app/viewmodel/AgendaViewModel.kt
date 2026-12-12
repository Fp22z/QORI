package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.R
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.ProgramacionRequest
import com.qori.app.data.model.RegistroAgenda
import com.qori.app.repository.AgendaRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import retrofit2.HttpException
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

internal class AgendaViewModel(private val agenda: AgendaRepository) : ViewModel() {
    private val zona = ZoneId.of("America/Lima")
    var mes by mutableStateOf(YearMonth.now(zona))
        private set
    var registros by mutableStateOf<List<RegistroAgenda>>(emptyList())
        private set
    var cuentas by mutableStateOf<List<AccountResponse>>(emptyList())
        private set
    var categorias by mutableStateOf<List<CategoryResponse>>(emptyList())
        private set
    var ocupado by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set

    // Carga los datos del dominio y publica el resultado o el error de consulta en el estado de pantalla.
    fun cargar(token: String, destino: YearMonth = mes) = ejecutar {
        registros = agenda.consultar(token, destino)
        mes = destino
    }

    // Indica si el calendario puede avanzar sin salir del rango permitido.
    fun puedeAvanzar() = mes < YearMonth.now(zona).plusMonths(12)

    // Carga opciones y actualiza el estado visible con el resultado o el error.
    fun cargarOpciones(token: String, tipo: String) = ejecutar {
        categorias = emptyList()
        cuentas = agenda.cuentas(token)
        categorias = agenda.categorias(token, tipo)
    }

    // "HU 32 aquí empieza"
    private var solicitudAnterior: ProgramacionRequest? = null

    // Programa y actualiza el estado visible con el resultado o el error.
    fun programar(
        token: String, cuenta: String?, categoria: String?, tipo: String,
        importe: String, descripcion: String, fecha: String, frecuencia: String,
        cerrar: () -> Unit
    ) {
        if (ocupado) return
        val monto = importe.trim().replace(',', '.').toBigDecimalOrNull()
        val inicio = runCatching { LocalDate.parse(fecha.trim()) }.getOrNull()
        val hoy = LocalDate.now(zona)
        if (cuenta == null || categoria == null || monto == null || monto.signum() <= 0 ||
            monto.scale() > 2 || monto >= LIMITE_IMPORTE || inicio == null ||
            inicio < hoy || inicio > hoy.plusDays(366) || descripcion.trim().length > 250
        ) {
            error = R.string.agenda_datos_invalidos
            return
        }
        val formulario = ProgramacionRequest(
            "", cuenta, categoria, tipo, monto.toPlainString(), descripcion.trim(), inicio.toString(), frecuencia
        )
        val previa = solicitudAnterior
        val datos = if (previa != null && previa.copy(solicitud_id = "") == formulario) {
            previa
        } else {
            formulario.copy(solicitud_id = UUID.randomUUID().toString())
        }
        solicitudAnterior = datos
        ejecutar {
            agenda.programar(token, datos)
            solicitudAnterior = null
            cerrar()
            val nuevoMes = YearMonth.from(inicio)
            registros = agenda.consultar(token, nuevoMes)
            mes = nuevoMes
        }
    }

    // "HU 33 aquí empieza"
    // Revisa y actualiza el estado visible con el resultado o el error.
    fun revisar(token: String, id: String, confirmar: Boolean, cerrar: () -> Unit) = ejecutar {
        agenda.revisar(token, id, confirmar)
        cerrar()
        registros = agenda.consultar(token, mes)
    }

    // Limpia error y actualiza el estado visible con el resultado o el error.
    fun limpiarError() { error = null }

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
                val codigo = runCatching {
                    JSONObject(ex.response()?.errorBody()?.string().orEmpty())
                        .optJSONObject("detail")?.optString("code")
                }.getOrNull()
                error = when {
                    ex.code() == 401 -> R.string.agenda_sesion
                    codigo == "SALDO_INSUFICIENTE" -> R.string.agenda_saldo
                    codigo == "OCURRENCIA_AUN_NO_VENCE" -> R.string.agenda_fecha_pendiente
                    ex.code() == 409 -> R.string.agenda_conflicto
                    ex.code() == 422 || ex.code() == 404 -> R.string.agenda_datos_invalidos
                    else -> R.string.agenda_error
                }
            } catch (_: Exception) {
                error = R.string.agenda_error
            } finally {
                ocupado = false
            }
        }
    }

    private companion object {
        val LIMITE_IMPORTE = "1000000000000".toBigDecimal()
    }
}
