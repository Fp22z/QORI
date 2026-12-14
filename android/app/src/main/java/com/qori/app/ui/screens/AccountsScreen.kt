package com.qori.app.ui.screens

import androidx.compose.ui.Alignment
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.qori.app.ui.TituloQori
import com.qori.app.ui.IconoQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.EstadoVacioQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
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

// Compone la pantalla de cuentas con el estado disponible y conecta las acciones del usuario.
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
            title = { Text(stringResource(R.string.ui_desactivar_cuenta)) },
            text = {
                Text(
                    stringResource(R.string.account_deactivate_notice, cuenta.name) + " " +
                        stringResource(R.string.ui_su_historial_se_conservara)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    cuentaParaDesactivar = null
                    accountsViewModel.desactivarCuenta(token, cuenta.id)
                }) { Text(stringResource(R.string.ui_desactivar)) }
            },
            dismissButton = {
                TextButton(onClick = { cuentaParaDesactivar = null }) { Text(stringResource(R.string.ui_cancelar)) }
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
        contentPadding = PaddingValues(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                TextButton(onClick = onBack, enabled = !ocupado) {
                    Text(stringResource(R.string.profile_back))
                }

                TituloQori(
                    stringResource(R.string.home_accounts),
                    stringResource(R.string.ui_saldo_por_cuenta_virtual)
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = onCreate,
                    enabled = !ocupado,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.ui_agregar_cuenta))
                }

                if (!accounts.isNullOrEmpty()) {
                    OutlinedButton(
                        onClick = onIncome,
                        enabled = !ocupado,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.ui_registrar_ingreso))
                    }
                }

                TextButton(onClick = onCategories, enabled = !ocupado) {
                    Text(stringResource(R.string.ui_consultar_categorias))
                }
            }
        }

        if (ocupado) {
            item(span = { GridItemSpan(maxLineSpan) }) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }
        if (aviso != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(mensajeQori(aviso)) }
        }
        errorDesactivacion?.let { mensaje ->
            item(span = { GridItemSpan(maxLineSpan) }) { Text(mensajeQori(mensaje), color = MaterialTheme.colorScheme.error) }
        }

        when {
            error.isNotEmpty() -> item(
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Column {
                    Text(
                        mensajeQori(error),
                        color = MaterialTheme.colorScheme.error
                    )

                    TextButton(
                        enabled = !ocupado,
                        onClick = {
                            accountsViewModel.reintentar(token)
                        }
                    ) {
                        Text(stringResource(R.string.common_retry))
                    }
                }
            }

            accounts == null -> item {
                CircularProgressIndicator()
            }

            accounts.isEmpty() -> item(
                span = { GridItemSpan(maxLineSpan) }
            ) {
                EstadoVacioQori(
                    stringResource(R.string.ui_todavia_no_tienes_cuentas) +
                        stringResource(R.string.ui_agrega_una_para_registrar_tus_ingresos),
                    R.drawable.ic_qori_nav_cuentas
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
                                stringResource(R.string.ui_saldo_disponible),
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
                                        stringResource(R.string.ui_reservado) + formatMoney(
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
                    var menu by remember { mutableStateOf(false) }
                    TarjetaQori {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IconoQori(R.drawable.ic_qori_nav_cuentas)
                            Column(Modifier.weight(1f)) {
                                Text(account.name, style = MaterialTheme.typography.titleMedium)
                                Text(account.currency, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(
                            formatMoney(account.currency, account.availableBalance.toBigDecimal()),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(stringResource(R.string.ui_disponible), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box {
                            TextButton(onClick = { menu = true }, enabled = !ocupado) {
                                Text(stringResource(R.string.qori_account_actions))
                            }
                            DropdownMenu(expanded = menu && !ocupado, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.ui_editar_cuenta)) }, onClick = {
                                    menu = false
                                    onEdit(account.id)
                                })
                                DropdownMenuItem(text = { Text(stringResource(R.string.ui_desactivar_cuenta)) }, onClick = {
                                    menu = false
                                    cuentaParaDesactivar = account
                                })
                            }
                        }
                    }
                }
            }
        }


    }
}

// Formatea un importe con la moneda correspondiente para mostrarlo en pantalla.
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
