package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CreateIncomeRequest
import com.qori.app.repository.IncomeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class IncomeViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val repository = IncomeRepository()
    private var cargaActual: Job? = null

    var accounts by mutableStateOf<List<AccountResponse>?>(null)
        private set

    var categories by mutableStateOf<List<CategoryResponse>?>(null)
        private set

    var loadError by mutableStateOf("")
        private set

    var error by mutableStateOf("")
        private set

    var saving by mutableStateOf(false)
        private set

    var saved by mutableStateOf(false)
        private set

    var pendingRetry by mutableStateOf(
        savedStateHandle["pendingRetry"] ?: false
    )
        private set

    private var confirmationId: String
        get() = savedStateHandle["confirmationId"] ?: ""
        set(value) {
            savedStateHandle["confirmationId"] = value
        }


    private fun guardarIngresoPendiente(
        accountId: String,
        categoryId: String,
        date: String,
        amount: String
    ) {
        savedStateHandle["retryAccountId"] = accountId
        savedStateHandle["retryCategoryId"] = categoryId
        savedStateHandle["retryDate"] = date
        savedStateHandle["retryAmount"] = amount
    }

    private fun limpiarIngresoPendiente() {
        savedStateHandle.remove<String>("retryAccountId")
        savedStateHandle.remove<String>("retryCategoryId")
        savedStateHandle.remove<String>("retryDate")
        savedStateHandle.remove<String>("retryAmount")
    }


    private fun actualizarReintento(value: Boolean) {
        pendingRetry = value
        savedStateHandle["pendingRetry"] = value
    }

    fun cargarDatos(token: String) {
        cargaActual?.cancel()

        cargaActual = viewModelScope.launch {
            accounts = null
            categories = null
            loadError = ""

            try {
                val cuentasResponse = repository.obtenerCuentas(token)
                val cuentas = cuentasResponse.body()

                if (!cuentasResponse.isSuccessful || cuentas == null) {
                    loadError = mensajeCarga(cuentasResponse.code())
                    return@launch
                }

                accounts = cuentas

                val categoriasResponse = repository.obtenerCategorias(token)
                val categorias = categoriasResponse.body()

                if (!categoriasResponse.isSuccessful || categorias == null) {
                    loadError = mensajeCarga(categoriasResponse.code())
                    return@launch
                }

                categories = categorias

            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                loadError = "No hay conexión con el servidor."
            }
        }
    }

    private fun mensajeCarga(code: Int): String {
        return if (code == 401) {
            "Tu sesión expiró. Vuelve a iniciar sesión."
        } else {
            "No se pudieron cargar los datos."
        }
    }


    fun registrarIngreso(
        token: String,
        accountId: String,
        categoryId: String,
        date: String,
        amount: String
    ) {
        if (saving) return

        val normalizedAmount = amount.trim().replace(',', '.')
        val today = LocalDate.now(ZoneId.of("America/Lima"))

        if (!pendingRetry) {
            val account = accounts.orEmpty().find { it.id == accountId }

            val selectedDate = runCatching {
                LocalDate.parse(date)
            }.getOrNull()

            val openingDate = account?.let {
                runCatching {
                    LocalDate.parse(it.openingOn)
                }.getOrNull()
            }

            error = when {
                account == null ->
                    "Selecciona una cuenta."

                categories.orEmpty().none { it.id == categoryId } ->
                    "Selecciona una categoría de ingreso."

                selectedDate == null ->
                    "Selecciona una fecha válida."

                selectedDate > today ->
                    "La fecha no puede estar en el futuro."

                openingDate == null ->
                    "No se pudo verificar la apertura de la cuenta."

                selectedDate < openingDate ->
                    "El ingreso no puede ser anterior a la apertura de la cuenta."

                !normalizedAmount.matches(
                    Regex("[0-9]{1,17}([.][0-9]{1,2})?")
                ) || normalizedAmount.toBigDecimal() <= BigDecimal.ZERO ->
                    "Ingresa un importe positivo con hasta dos decimales."

                else -> ""
            }

            if (error.isNotEmpty()) return

            confirmationId = UUID.randomUUID().toString()

            guardarIngresoPendiente(
                accountId,
                categoryId,
                date,
                normalizedAmount
            )
        }

        val pendingAccountId =
            savedStateHandle.get<String>("retryAccountId")

        val pendingCategoryId =
            savedStateHandle.get<String>("retryCategoryId")

        val pendingDate =
            savedStateHandle.get<String>("retryDate")

        val pendingAmount =
            savedStateHandle.get<String>("retryAmount")

        if (
            confirmationId.isEmpty() ||
            pendingAccountId == null ||
            pendingCategoryId == null ||
            pendingDate == null ||
            pendingAmount == null
        ) {
            error = "No se pudo recuperar la confirmación pendiente."
            return
        }

        val ingreso = CreateIncomeRequest(
            pendingAccountId,
            pendingCategoryId,
            pendingDate,
            pendingAmount,
            confirmationId
        )

        saving = true
        saved = false
        actualizarReintento(true)
        error = ""

        viewModelScope.launch {
            try {
                val response = repository.registrarIngreso(token, ingreso)

                if (response.isSuccessful && response.body() != null) {
                    actualizarReintento(false)
                    confirmationId = ""
                    limpiarIngresoPendiente()
                    saved = true
                } else {
                    val code = response.code()

                    if (code in 400..499 &&
                        code !in listOf(401, 408, 409, 429)
                    ) {
                        actualizarReintento(false)
                        confirmationId = ""
                        limpiarIngresoPendiente()
                    }

                    error = when (code) {
                        401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
                        404 -> "La cuenta ya no está disponible."
                        409 -> "No se pudo confirmar el estado del ingreso. No crees otra confirmación hasta verificar el movimiento."
                        422 -> "Revisa la cuenta, la categoría, la fecha y el importe."
                        else -> "No se pudo confirmar el ingreso. Reintenta con los mismos datos."
                    }
                }

            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                error = "Se perdió la conexión. Reintenta la misma confirmación."
            } finally {
                saving = false
            }
        }
    }


    fun consumirGuardado() {
        saved = false
    }
}