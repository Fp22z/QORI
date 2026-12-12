package com.qori.app.ui.screens

import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qori.app.viewmodel.BalancesViewModel
import java.math.BigDecimal
import java.util.Locale

// HU10 - Consultar saldos
// Muestra por moneda y por cuenta: saldo registrado (IND07), reservado en metas y disponible (IND08).
// Solo cuentan los movimientos confirmados. Soles y dólares nunca se suman.
// Compone la pantalla de saldos con el estado disponible y conecta las acciones del usuario.
@Composable
fun BalancesScreen(
    token: String,
    onBack: () -> Unit,
    balancesViewModel: BalancesViewModel = viewModel()
) {
    val data = balancesViewModel.balances
    val error = balancesViewModel.error

    BackHandler(onBack = onBack)
    LaunchedEffect(token) {
        balancesViewModel.cargarSaldos(token)
    }
    DisposableEffect(balancesViewModel) {
        onDispose {
            balancesViewModel.limpiarConsulta()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { TextButton(onClick = onBack) { Text(stringResource(R.string.profile_back)) } }
        item {
            Text(stringResource(R.string.ui_mis_saldos), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.ui_registrado_saldo_inicial_ingresos_gastos_transfe) +
                    stringResource(R.string.ui_disponible_registrado_reservado_en_metas),
                style = MaterialTheme.typography.bodySmall
            )
        }
        val current = data
        when {
            error.isNotEmpty() -> item {
                Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { balancesViewModel.cargarSaldos(token) }) { Text(stringResource(R.string.common_retry)) }
            }
            current == null -> item { CircularProgressIndicator() }
            current.accounts.isEmpty() -> item {
                Text(stringResource(R.string.ui_todavia_no_tienes_cuentas_crea_una_para_ver_tus))
            }
            else -> {
                items(current.totals, key = { it.currency }) { total ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(
                                if (total.currency == "PEN") stringResource(R.string.ui_total_en_soles) else stringResource(R.string.ui_total_en_dolares),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                balanceMoney(total.currency, total.availableBalance),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(stringResource(R.string.ui_disponible), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            BalanceRow(stringResource(R.string.ui_registrado), balanceMoney(total.currency, total.registeredBalance))
                            BalanceRow(stringResource(R.string.ui_reservado_en_metas), balanceMoney(total.currency, total.reservedBalance))
                        }
                    }
                }
                item { Text(stringResource(R.string.ui_por_cuenta), style = MaterialTheme.typography.titleMedium) }
                items(current.accounts, key = { it.id }) { account ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(account.name, style = MaterialTheme.typography.titleMedium)
                            Text("${accountTypeName(account.type)} · ${account.currency}", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(6.dp))
                            BalanceRow(stringResource(R.string.ui_saldo_inicial), balanceMoney(account.currency, account.openingBalance))
                            BalanceRow(stringResource(R.string.ui_registrado), balanceMoney(account.currency, account.registeredBalance))
                            BalanceRow(stringResource(R.string.ui_reservado_2), balanceMoney(account.currency, account.reservedBalance))
                            BalanceRow(stringResource(R.string.ui_disponible), balanceMoney(account.currency, account.availableBalance), bold = true)
                        }
                    }
                }
            }
        }
    }
}

// Muestra una fila de saldo con el formato y énfasis indicados.
@Composable
private fun BalanceRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Text(value, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}

// Convierte el tipo de cuenta en la etiqueta visible correspondiente.
@Composable
private fun accountTypeName(type: String): String = when (type) {
    "CASH" -> stringResource(R.string.ui_efectivo)
    "BANK" -> stringResource(R.string.ui_banco)
    "DIGITAL_WALLET" -> stringResource(R.string.ui_billetera_digital)
    else -> type
}

// Formatea el saldo según la moneda indicada.
private fun balanceMoney(currency: String, value: String): String {
    val symbol = if (currency == "PEN") "S/" else "US$"
    val number = value.toBigDecimalOrNull() ?: BigDecimal.ZERO
    return "$symbol " + String.format(Locale.forLanguageTag("es-PE"), "%,.2f", number)
}
