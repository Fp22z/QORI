package com.qori.app.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.qori.app.data.model.AccountResponse
import com.qori.app.repository.ConfirmacionPendiente
import com.qori.app.repository.ConfirmacionesPendientes
import com.qori.app.repository.EstadoEnvio
import java.io.IOException

class ConfirmacionAnteriorViewModel(
    private val estado: SavedStateHandle,
    esGasto: Boolean
) : ViewModel() {

    private val pendiente = if (esGasto) "expensePendingRetry" else "pendingRetry"
    private val requestId = if (esGasto) "expenseConfirmationId" else "confirmationId"
    private val cuenta = if (esGasto) "expenseAccountId" else "retryAccountId"
    private val categoria = if (esGasto) "expenseCategoryId" else "retryCategoryId"
    private val fecha = if (esGasto) "expenseDate" else "retryDate"
    private val importe = if (esGasto) "expenseAmount" else "retryAmount"

    // Comprueba si existe PENdiente de cuenta y actualiza el estado visible con el resultado o el error.
    fun tienePendienteDeCuenta(cuentaId: String): Boolean =
        estado.get<Boolean>(pendiente) == true && estado.get<String>(cuenta).equals(cuentaId, ignoreCase = true)

    // Comprueba si existe PENdiente de categoría y actualiza el estado visible con el resultado o el error.
    fun tienePendienteDeCategoria(categoriaId: String): Boolean =
        estado.get<Boolean>(pendiente) == true && estado.get<String>(categoria).equals(categoriaId, ignoreCase = true)

    // Recupera los datos de confirmación anteriores para completar los campos del formulario.
    suspend fun recuperar(
        cuentasDelUsuario: List<AccountResponse>,
        confirmaciones: ConfirmacionesPendientes
    ): ConfirmacionPendiente? {
        val guardada = confirmaciones.leer()
        if (estado.get<Boolean>(pendiente) != true) return guardada

        // El formato anterior no guardaba al titular. Se comprueba la cuenta con el GET autenticado.
        val cuentaId = estado.get<String>(cuenta)
        if (cuentaId == null || cuentasDelUsuario.none { it.id == cuentaId }) return guardada

        val anterior = ConfirmacionPendiente(
            cuentaId,
            leerCampo(categoria),
            leerCampo(fecha),
            leerCampo(importe),
            leerCampo(requestId),
            EstadoEnvio.REINTENTO
        )
        val actual = guardada ?: confirmaciones.guardarSiNoExiste(anterior)
        if (actual == anterior.copy(estadoEnvio = actual.estadoEnvio)) {
            estado.remove<Boolean>(pendiente)
            listOf(requestId, cuenta, categoria, fecha, importe).forEach { estado.remove<String>(it) }
        }
        return actual
    }

    // Lee campo y actualiza el estado visible con el resultado o el error.
    private fun leerCampo(clave: String): String {
        return estado.get<String>(clave)?.takeIf { it.isNotBlank() }
            ?: throw IOException("La confirmación anterior está incompleta.")
    }
}
