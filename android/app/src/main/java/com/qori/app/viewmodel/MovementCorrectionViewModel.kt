package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParser
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CorrectMovementRequest
import com.qori.app.data.model.MovementCorrectionResponse
import com.qori.app.repository.MovementCorrectionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

internal class MovementCorrectionViewModel(
    private val repository: MovementCorrectionRepository,
    private val movimientoId: String,
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {
    var movimiento by mutableStateOf<MovementCorrectionResponse?>(null)
        private set
    var categorias by mutableStateOf<List<CategoryResponse>>(emptyList())
        private set
    var cargando by mutableStateOf(false)
        private set
    var guardando by mutableStateOf(false)
        private set
    var guardado by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    // Carga los datos del dominio y publica el resultado o el error de consulta en el estado de pantalla.
    fun cargar(token: String) {
        if (cargando || guardando || guardado) return
        cargando = true
        movimiento = null
        error = null
        viewModelScope.launch {
            try {
                val actual = repository.cargar(token, movimientoId)
                require(actual.id == movimientoId && actual.type in listOf("INCOME", "EXPENSE"))
                LocalDate.parse(actual.occurredOn)
                LocalDate.parse(actual.openingOn)
                val disponibles = repository.categorias(token, actual.type)
                ensureActive()
                categorias = disponibles
                movimiento = actual
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                error = mensaje(e, "No se pudo cargar el movimiento.")
            } finally {
                if (isActive) cargando = false
            }
        }
    }

    // Guarda y actualiza el estado visible con el resultado o el error.
    fun guardar(token: String, importe: String, fecha: LocalDate, categoriaId: String) {
        val actual = movimiento ?: return
        if (cargando || guardando || guardado) return
        val normalizado = importe.trim().replace(',', '.')
        val hoy = LocalDate.now(ZoneId.of("America/Lima"))
        error = when {
            !normalizado.matches(Regex("[0-9]{1,17}([.][0-9]{1,2})?")) ||
                normalizado.toBigDecimal().signum() <= 0 -> "Ingresa un importe positivo con hasta dos decimales."
            fecha < LocalDate.parse(actual.openingOn) || fecha > hoy -> "La fecha debe estar entre la apertura de la cuenta y hoy."
            categorias.none { it.id == categoriaId } -> "Selecciona una categoría activa del mismo tipo."
            else -> null
        }
        if (error != null) return

        guardando = true
        viewModelScope.launch {
            try {
                val respuesta = repository.guardar(
                    token, movimientoId, CorrectMovementRequest(actual.revision, categoriaId, fecha.toString(), normalizado)
                )
                ensureActive()
                require(respuesta.id == movimientoId)
                guardado = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                error = mensaje(e, "No se pudo guardar la corrección.")
            } finally {
                if (isActive) guardando = false
            }
        }
    }

    // Construye el mensaje para y actualiza el estado visible con el resultado o el error.
    private fun mensaje(fallo: Exception, general: String): String {
        if (fallo is IOException) return "No se pudo confirmar la respuesta. Revisa la conexión e intenta de nuevo."
        if (fallo !is HttpException) return general
        val detalle = fallo.response()?.errorBody()?.use { cuerpo ->
            runCatching { JsonParser.parseString(cuerpo.string()).asJsonObject.get("detail") }.getOrNull()
        }
        return when (fallo.code()) {
            401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
            404 -> "Movimiento no encontrado."
            409 -> detalle?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                ?: "El movimiento cambió o ya no se puede editar."
            422 -> when {
                detalle?.isJsonObject == true && detalle.asJsonObject.get("code")?.takeIf { it.isJsonPrimitive }?.asString == "SALDO_INSUFICIENTE" ->
                    "La corrección supera el saldo disponible de la cuenta."
                detalle?.isJsonPrimitive == true && detalle.asJsonPrimitive.isString -> detalle.asString
                else -> "Revisa los datos de la corrección."
            }
            else -> general
        }
    }
}
