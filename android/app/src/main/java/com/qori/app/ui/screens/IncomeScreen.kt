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
import com.qori.app.viewmodel.IncomeViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun IncomeScreen(
    token: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    incomeViewModel: IncomeViewModel
) {
    val context = LocalContext.current
    val today = LocalDate.now(ZoneId.of("America/Lima"))

    var accountId by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable {
        mutableStateOf(today.toString())
    }
    var amount by rememberSaveable { mutableStateOf("") }

    val accounts = incomeViewModel.accounts
    val categories = incomeViewModel.categories
    val loadError = incomeViewModel.loadError
    val error = incomeViewModel.error
    val saving = incomeViewModel.saving
    val verificando = incomeViewModel.verificando
    val ocupado = saving || verificando
    val cargandoFormulario = loadError.isEmpty() && (accounts == null || categories == null)
    val pendiente = incomeViewModel.pendiente
    val pendingRetry = pendiente != null
    val saved = incomeViewModel.saved

    BackHandler {
        if (!ocupado) onBack()
    }

    LaunchedEffect(token) {
        incomeViewModel.cargarDatos(token)
    }

    LaunchedEffect(saved) {
        if (saved) {
            incomeViewModel.consumirGuardado()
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
            "Registrar ingreso",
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
                        incomeViewModel.cargarDatos(token)
                    }
                ) {
                    Text("Reintentar")
                }
            }

            accounts == null || categories == null -> {
                CircularProgressIndicator()
            }

            accounts.isEmpty() && !pendingRetry -> {
                Text("Agrega una cuenta antes de registrar un ingreso.")
            }

            categories.isEmpty() && !pendingRetry -> {
                Text("Todavía no hay categorías de ingreso disponibles.")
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

                AccountSelector(
                    label = "Categoría de ingreso",
                    value = pendiente?.categoryId ?: categoryId,
                    options = categories.associate {
                        it.id to it.name
                    },
                    enabled = editable,
                    onSelect = { categoryId = it }
                )

                Text(
                    "Fecha del ingreso",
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
                    enabled = !ocupado,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        incomeViewModel.registrarIngreso(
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
                            else -> "Confirmar ingreso"
                        }
                    )
                }
            }
        }

        if (pendingRetry) {
            OutlinedButton(
                onClick = { incomeViewModel.verificarConfirmacion(token) },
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
