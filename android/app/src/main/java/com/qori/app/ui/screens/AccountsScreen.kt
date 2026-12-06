package com.qori.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qori.app.data.model.AccountResponse
import com.qori.app.viewmodel.AccountsViewModel
import java.text.NumberFormat
import java.util.Locale

@Composable
fun AccountsScreen(
    token: String,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onIncome: () -> Unit,
    onCategories: () -> Unit,
    accountsViewModel: AccountsViewModel,
    onEdit: (String) -> Unit
) {
    val accounts = accountsViewModel.accounts
    val error = accountsViewModel.error
    val ocupado = accountsViewModel.desactivando
    val aviso = accountsViewModel.avisoDesactivacion
    val errorDesactivacion = accountsViewModel.errorDesactivacion
    val estadoLista = rememberLazyGridState()
    var cuentaParaDesactivar by remember { mutableStateOf<AccountResponse?>(null) }

    BackHandler { if (!accountsViewModel.desactivando) onBack() }

    cuentaParaDesactivar?.let { cuenta ->
        AlertDialog(
            onDismissRequest = { cuentaParaDesactivar = null },
            title = { Text("Desactivar cuenta") },
            text = {
                Text(
                    "La cuenta «${cuenta.name}» dejará de estar disponible para nuevos movimientos. " +
                        "Su historial se conservará."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    cuentaParaDesactivar = null
                    accountsViewModel.desactivarCuenta(token, cuenta.id)
                }) { Text("Desactivar") }
            },
            dismissButton = {
                TextButton(onClick = { cuentaParaDesactivar = null }) { Text("Cancelar") }
            }
        )
    }

    LaunchedEffect(token) {
        accountsViewModel.cargarCuentas(token)
    }

    LaunchedEffect(aviso, errorDesactivacion) {
        if (aviso != null || errorDesactivacion != null) estadoLista.scrollToItem(0)
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(240.dp),
        state = estadoLista,
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                TextButton(onClick = onBack, enabled = !ocupado) {
                    Text("Volver")
                }

                Text(
                    "Mis cuentas",
                    style = MaterialTheme.typography.headlineSmall
                )

                Text(
                    "Saldo por cuenta virtual",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (ocupado) {
            item(span = { GridItemSpan(maxLineSpan) }) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }
        if (aviso != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(aviso) }
        }
        errorDesactivacion?.let { mensaje ->
            item(span = { GridItemSpan(maxLineSpan) }) { Text(mensaje, color = MaterialTheme.colorScheme.error) }
        }

        when {
            error.isNotEmpty() -> item(
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Column {
                    Text(
                        error,
                        color = MaterialTheme.colorScheme.error
                    )

                    TextButton(
                        enabled = !ocupado,
                        onClick = {
                            accountsViewModel.reintentar(token)
                        }
                    ) {
                        Text("Reintentar")
                    }
                }
            }

            accounts == null -> item {
                CircularProgressIndicator()
            }

            accounts.isEmpty() -> item(
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Text(
                    "Todavía no tienes cuentas. " +
                            "Agrega una para registrar tus ingresos."
                )
            }

            else -> {
                val current = accounts

                item(span = { GridItemSpan(maxLineSpan) }) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor =
                                MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Text(
                                "Saldo disponible",
                                style = MaterialTheme.typography.titleMedium
                            )

                            current.groupBy { it.currency }
                                .forEach { (currency, sameCurrency) ->
                                    Text(
                                        formatMoney(
                                            currency,
                                            sameCurrency.sumOf {
                                                it.availableBalance.toBigDecimal()
                                            }
                                        ),
                                        style = MaterialTheme.typography.headlineSmall
                                    )

                                    Text(
                                        "Reservado: " + formatMoney(
                                            currency,
                                            sameCurrency.sumOf {
                                                it.reservedBalance.toBigDecimal()
                                            }
                                        )
                                    )
                                }
                        }
                    }
                }

                items(current, key = { it.id }) { account ->
                    OutlinedCard(
                        Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                account.name,
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text(
                                "${account.currency} · Disponible " +
                                        formatMoney(
                                            account.currency,
                                            account.availableBalance.toBigDecimal()
                                        )
                            )

                            TextButton(onClick = { onEdit(account.id) }, enabled = !ocupado) {
                                Text("Editar cuenta")
                            }

                            TextButton(onClick = { cuentaParaDesactivar = account }, enabled = !ocupado) {
                                Text("Desactivar cuenta")
                            }
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Button(
                    onClick = onCreate,
                    enabled = !ocupado,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ Agregar cuenta")
                }

                if (!accounts.isNullOrEmpty()) {
                    OutlinedButton(
                        onClick = onIncome,
                        enabled = !ocupado,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Registrar ingreso")
                    }
                }

                TextButton(onClick = onCategories, enabled = !ocupado) {
                    Text("Consultar categorías")
                }
            }
        }
    }
}

private fun formatMoney(
    currency: String,
    amount: java.math.BigDecimal
): String {
    val formatter = NumberFormat.getNumberInstance(
        Locale.forLanguageTag("es-PE")
    )

    formatter.minimumFractionDigits = 2
    formatter.maximumFractionDigits = 2

    val symbol = if (currency == "PEN") "S/" else "US$"

    return "$symbol ${formatter.format(amount)}"
}
