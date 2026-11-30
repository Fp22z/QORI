package com.qori.app.ui.screens

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qori.app.viewmodel.CreateAccountViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun CreateAccountScreen(
    token: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    createAccountViewModel: CreateAccountViewModel = viewModel()
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var openingDate by remember { mutableStateOf<LocalDate?>(null) }

    val context = LocalContext.current

    val saving = createAccountViewModel.saving
    val error = createAccountViewModel.error
    val saved = createAccountViewModel.saved

    LaunchedEffect(saved) {
        if (saved) {
            createAccountViewModel.consumirGuardado()
            onSaved()
        }
    }

    BackHandler {
        if (!saving) onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Cuenta financiera",
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            "Crear cuenta virtual",
            style = MaterialTheme.typography.bodySmall
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = !saving,
            label = { Text("Nombre de la cuenta") },
            singleLine = true
        )

        AccountSelector(
            label = "Tipo de cuenta",
            value = type,
            options = mapOf(
                "CASH" to "Efectivo",
                "BANK" to "Banco",
                "DIGITAL_WALLET" to "Billetera digital"
            ),
            enabled = !saving,
            onSelect = { type = it }
        )

        AccountSelector(
            label = "Moneda",
            value = currency,
            options = mapOf(
                "PEN" to "Soles",
                "USD" to "Dólares"
            ),
            enabled = !saving,
            onSelect = { currency = it }
        )

        OutlinedTextField(
            value = balance,
            onValueChange = { balance = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = !saving,
            label = { Text("Saldo inicial") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal
            )
        )

        Text(
            "Fecha de inicio",
            style = MaterialTheme.typography.labelMedium
        )

        OutlinedButton(
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val initialDate = openingDate
                    ?: LocalDate.now(ZoneId.of("America/Lima"))

                DatePickerDialog(
                    context,
                    { _, year, month, day ->
                        openingDate = LocalDate.of(
                            year,
                            month + 1,
                            day
                        )
                    },
                    initialDate.year,
                    initialDate.monthValue - 1,
                    initialDate.dayOfMonth
                ).show()
            }
        ) {
            Text(
                openingDate?.format(
                    DateTimeFormatter.ofPattern("dd/MM/yyyy")
                ) ?: "Seleccionar fecha"
            )
        }

        if (error.isNotEmpty()) {
            Text(
                error,
                color = MaterialTheme.colorScheme.error
            )
        }

        Button(
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                createAccountViewModel.crearCuenta(
                    token = token,
                    nombre = name,
                    tipo = type,
                    moneda = currency,
                    saldo = balance,
                    fecha = openingDate
                )
            }
        ) {
            Text(
                if (saving) "Guardando…" else "Guardar cuenta"
            )
        }

        TextButton(
            enabled = !saving,
            onClick = onBack
        ) {
            Text("Cancelar")
        }
    }
}

@Composable
internal fun AccountSelector(
    label: String,
    value: String,
    options: Map<String, String>,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            val selected = options[value]

            Text(
                if (selected == null) {
                    label
                } else {
                    "$label: $selected"
                }
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
            }
        ) {
            options.forEach { (key, description) ->
                DropdownMenuItem(
                    text = { Text(description) },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    }
                )
            }
        }
    }
}
