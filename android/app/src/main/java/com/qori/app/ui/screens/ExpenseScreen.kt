package com.qori.app.ui.screens

import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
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
// "HU 9 aquí empieza"
// Compone la pantalla de gastos con el estado disponible y conecta las acciones del usuario.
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
            stringResource(R.string.home_expense),
            style = MaterialTheme.typography.headlineSmall
        )

        when {
            loadError.isNotEmpty() -> {
                Text(
                    mensajeQori(loadError),
                    color = MaterialTheme.colorScheme.error
                )

                if (error.isNotEmpty() && pendingRetry) {
                    Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
                }
                TextButton(
                    enabled = !ocupado,
                    onClick = {
                        expenseViewModel.cargarDatos(token)
                    }
                ) {
                    Text(stringResource(R.string.common_retry))
                }
            }

            accounts == null || categories == null -> {
                CircularProgressIndicator()
            }

            accounts.isEmpty() && !pendingRetry -> {
                Text(stringResource(R.string.ui_agrega_una_cuenta_antes_de_registrar_un_gasto))
            }

            categories.isEmpty() && !pendingRetry -> {
                Text(stringResource(R.string.ui_todavia_no_hay_categorias_de_gasto_disponibles))
            }

            else -> {
                val editable = !ocupado && !pendingRetry

                AccountSelector(
                    label = stringResource(R.string.ui_cuenta),
                    value = pendiente?.accountId ?: accountId,
                    options = accounts.associate {
                        it.id to "${it.name} · ${it.currency}"
                    },
                    enabled = editable,
                    onSelect = { accountId = it }
                )

                if (selectedAccount != null) {
                    Text(
                        stringResource(R.string.ui_disponible_2) + expenseMoney(
                            selectedAccount.currency,
                            selectedAccount.availableBalance.toBigDecimal()
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                AccountSelector(
                    label = stringResource(R.string.ui_categoria_de_gasto),
                    value = pendiente?.categoryId ?: categoryId,
                    options = categories.associate {
                        it.id to it.name
                    },
                    enabled = editable,
                    onSelect = { categoryId = it }
                )

                Text(
                    stringResource(R.string.ui_fecha_del_gasto),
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
                    onValueChange = {
                        amount = it
                        expenseViewModel.limpiarErrorImporte()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = editable,
                    singleLine = true,
                    label = { Text(stringResource(R.string.ui_importe)) },
                    isError = expenseViewModel.errorImporte != null,
                    supportingText = { expenseViewModel.errorImporte?.let { Text(mensajeQori(it)) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    )
                )

                if (error.isNotEmpty()) {
                    Text(
                        mensajeQori(error),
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
                            saving -> stringResource(R.string.profile_saving)
                            pendingRetry -> stringResource(R.string.ui_reintentar_confirmacion)
                            else -> stringResource(R.string.ui_confirmar_gasto)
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
                Text(if (verificando) stringResource(R.string.ui_verificando) else stringResource(R.string.ui_verificar_estado))
            }
        }

        TextButton(
            enabled = !ocupado,
            onClick = onBack
        ) {
            Text(stringResource(R.string.profile_back))
        }
    }
}

// Formatea el importe del gasto según su moneda.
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
