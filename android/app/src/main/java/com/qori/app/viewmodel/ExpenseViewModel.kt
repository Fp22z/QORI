package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CreateExpenseRequest
import com.qori.app.repository.ExpenseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class ExpenseViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val repository = ExpenseRepository()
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
        savedStateHandle["expensePendingRetry"] ?: false
    )
        private set

    private var confirmationId: String
        get() = savedStateHandle["expenseConfirmationId"] ?: ""
        set(value) {
            savedStateHandle["expenseConfirmationId"] = value
        }

    private fun actualizarReintento(value: Boolean) {
        pendingRetry = value
        savedStateHandle["expensePendingRetry"] = value
    }

    private fun guardarGastoPendiente(
        accountId: String,
        categoryId: String,
        date: String,
        amount: String
    ) {
        savedStateHandle["expenseAccountId"] = accountId
        savedStateHandle["expenseCategoryId"] = categoryId
        savedStateHandle["expenseDate"] = date
        savedStateHandle["expenseAmount"] = amount
    }

    private fun limpiarGastoPendiente() {
        savedStateHandle.remove<String>("expenseAccountId")
        savedStateHandle.remove<String>("expenseCategoryId")
        savedStateHandle.remove<String>("expenseDate")
        savedStateHandle.remove<String>("expenseAmount")
        confirmationId = ""
        actualizarReintento(false)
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

    fun prepararGasto(
        token: String,
        accountId: String,
        categoryId: String,
        date: String,
        amount: String
    ) {
        if (saving) return

        if (pendingRetry) {
            enviarGasto(token)
            return
        }

        val account = accounts.orEmpty().find {
            it.id == accountId
        }

        val normalizedAmount = amount.trim().replace(',', '.')

        val selectedDate = runCatching {
            LocalDate.parse(date)
        }.getOrNull()

        val openingDate = account?.let {
            runCatching {
                LocalDate.parse(it.openingOn)
            }.getOrNull()
        }

        val validAmount = normalizedAmount.matches(
            Regex("[0-9]{1,17}([.][0-9]{1,2})?")
        )

        val amountValue = if (validAmount) {
            normalizedAmount.toBigDecimalOrNull()
        } else {
            null
        }

        val today = LocalDate.now(ZoneId.of("America/Lima"))

        error = when {
            account == null ->
                "Selecciona una cuenta."

            categories.orEmpty().none { it.id == categoryId } ->
                "Selecciona una categoría de gasto."

            selectedDate == null ->
                "Selecciona una fecha válida."

            selectedDate > today ->
                "La fecha no puede estar en el futuro."

            openingDate == null ->
                "No se pudo verificar la apertura de la cuenta."

            selectedDate < openingDate ->
                "El gasto no puede ser anterior a la apertura de la cuenta."

            amountValue == null ||
                    amountValue <= BigDecimal.ZERO ->
                "Ingresa un importe positivo con hasta dos decimales."

            else -> ""
        }

        if (error.isNotEmpty()) return

        confirmationId = UUID.randomUUID().toString()

        guardarGastoPendiente(
            accountId,
            categoryId,
            date,
            normalizedAmount
        )

        val availableBalance = account!!.availableBalance.toBigDecimal()

        if (amountValue!! > availableBalance) {
            error = "Saldo insuficiente. Disponible: " +
                    "${account.currency} ${availableBalance}"
            return
        }

        enviarGasto(token)
    }


    private fun enviarGasto(token: String) {
        if (saving) return

        val accountId =
            savedStateHandle.get<String>("expenseAccountId")

        val categoryId =
            savedStateHandle.get<String>("expenseCategoryId")

        val date =
            savedStateHandle.get<String>("expenseDate")

        val amount =
            savedStateHandle.get<String>("expenseAmount")

        if (
            confirmationId.isEmpty() ||
            accountId == null ||
            categoryId == null ||
            date == null ||
            amount == null
        ) {
            error = "No se pudo recuperar la confirmación pendiente."
            return
        }

        val gasto = CreateExpenseRequest(
            accountId,
            categoryId,
            date,
            amount,
            confirmationId
        )

        saving = true
        saved = false
        actualizarReintento(true)
        error = ""

        viewModelScope.launch {
            try {
                val response = repository.registrarGasto(token, gasto)

                if (response.isSuccessful && response.body() != null) {
                    limpiarGastoPendiente()
                    saved = true
                } else {
                    val code = response.code()

                    if (
                        code in 400..499 &&
                        code !in listOf(401, 408, 409, 429)
                    ) {
                        limpiarGastoPendiente()
                    }

                    error = when (code) {
                        401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
                        404 -> "La cuenta ya no está disponible."
                        409 -> "No se pudo confirmar el estado del gasto. Verifica el movimiento antes de crear otra confirmación."
                        422 -> "Revisa la cuenta, la categoría, la fecha y el importe."
                        else -> "No se pudo confirmar el gasto. Reintenta con los mismos datos."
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
