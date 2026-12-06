package com.qori.app.ui.screens

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.viewmodel.ExpenseViewModel
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ExpenseScreen(
    token: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    expenseViewModel: ExpenseViewModel
) {
    val context = LocalContext.current
    val today = LocalDate.now(ZoneId.of("America/Lima"))

    var accountId by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable {
        mutableStateOf(today.toString())
    }
    var amount by rememberSaveable { mutableStateOf("") }

    val accounts = expenseViewModel.accounts
    val categories = expenseViewModel.categories
    val loadError = expenseViewModel.loadError
    val error = expenseViewModel.error
    val saving = expenseViewModel.saving
    val verificando = expenseViewModel.verificando
    val ocupado = saving || verificando
    val cargandoFormulario = loadError.isEmpty() && (accounts == null || categories == null)
    val saved = expenseViewModel.saved
    val pendiente = expenseViewModel.pendiente
    val pendingRetry = pendiente != null

    val selectedAccount = accounts?.find {
        it.id == (pendiente?.accountId ?: accountId)
    }

    BackHandler {
        if (!ocupado) onBack()
    }

    LaunchedEffect(token) {
        expenseViewModel.cargarDatos(token)
    }

    LaunchedEffect(saved) {
        if (saved) {
            expenseViewModel.consumirGuardado()
            onSaved()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Registrar gasto",
            style = MaterialTheme.typography.headlineSmall
        )

        when {
            loadError.isNotEmpty() -> {
                Text(
                    loadError,
                    color = MaterialTheme.colorScheme.error
                )

                if (error.isNotEmpty() && pendingRetry) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
                TextButton(
                    enabled = !ocupado,
                    onClick = {
                        expenseViewModel.cargarDatos(token)
                    }
                ) {
                    Text("Reintentar")
                }
            }

            accounts == null || categories == null -> {
                CircularProgressIndicator()
            }

            accounts.isEmpty() && !pendingRetry -> {
                Text("Agrega una cuenta antes de registrar un gasto.")
            }

            categories.isEmpty() && !pendingRetry -> {
                Text("Todavía no hay categorías de gasto disponibles.")
            }

            else -> {
                val editable = !ocupado && !pendingRetry

                AccountSelector(
                    label = "Cuenta",
                    value = pendiente?.accountId ?: accountId,
                    options = accounts.associate {
                        it.id to "${it.name} · ${it.currency}"
                    },
                    enabled = editable,
                    onSelect = { accountId = it }
                )

                if (selectedAccount != null) {
                    Text(
                        "Disponible: " + expenseMoney(
                            selectedAccount.currency,
                            selectedAccount.availableBalance.toBigDecimal()
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                AccountSelector(
                    label = "Categoría de gasto",
                    value = pendiente?.categoryId ?: categoryId,
                    options = categories.associate {
                        it.id to it.name
                    },
                    enabled = editable,
                    onSelect = { categoryId = it }
                )

                Text(
                    "Fecha del gasto",
                    style = MaterialTheme.typography.labelMedium
                )

                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = editable,
                    onClick = {
                        val selected = LocalDate.parse(date)

                        DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                date = LocalDate.of(
                                    year,
                                    month + 1,
                                    day
                                ).toString()
                            },
                            selected.year,
                            selected.monthValue - 1,
                            selected.dayOfMonth
                        ).show()
                    }
                ) {
                    Text(
                        LocalDate.parse(pendiente?.date ?: date).format(
                            DateTimeFormatter.ofPattern("dd/MM/yyyy")
                        )
                    )
                }

                OutlinedTextField(
                    value = pendiente?.amount ?: amount,
                    onValueChange = { amount = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = editable,
                    singleLine = true,
                    label = { Text("Importe") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    )
                )

                if (error.isNotEmpty()) {
                    Text(
                        error,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !ocupado,
                    onClick = {
                        expenseViewModel.prepararGasto(
                            token = token,
                            accountId = accountId,
                            categoryId = categoryId,
                            date = date,
                            amount = amount
                        )
                    }
                ) {
                    Text(
                        when {
                            saving -> "Guardando…"
                            pendingRetry -> "Reintentar confirmación"
                            else -> "Confirmar gasto"
                        }
                    )
                }
            }
        }

        if (pendingRetry) {
            OutlinedButton(
                onClick = { expenseViewModel.verificarConfirmacion(token) },
                enabled = !ocupado && !cargandoFormulario,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (verificando) "Verificando…" else "Verificar estado")
            }
        }

        TextButton(
            enabled = !ocupado,
            onClick = onBack
        ) {
            Text("Volver")
        }
    }
}

private fun expenseMoney(
    currency: String,
    value: BigDecimal
): String {
    val symbol = if (currency == "PEN") "S/" else "US$"

    return "$symbol " + String.format(
        Locale.forLanguageTag("es-PE"),
        "%,.2f",
        value
    )
}
