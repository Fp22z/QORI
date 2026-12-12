package com.qori.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.MetaResponse
import com.qori.app.ui.mensajeQori
import com.qori.app.viewmodel.ReservasMetaViewModel
import java.text.NumberFormat

// "HU 25 aquí empieza"
// Reserva meta dialog y presenta la información en el componente de interfaz.
@Composable
internal fun ReservaMetaDialog(
    token: String,
    meta: MetaResponse,
    modelo: ReservasMetaViewModel,
    formato: NumberFormat,
    onReservada: () -> Unit,
    onCerrar: () -> Unit
) {
    var importe by rememberSaveable(meta.id) { mutableStateOf("") }
    val pendiente = modelo.pendiente
    val cuentas = modelo.cuentas
    val cuenta = cuentas?.find { it.id == modelo.cuentaId }
    val cerrar = { if (!modelo.guardando) onCerrar() }

    LaunchedEffect(token, meta.id) { modelo.abrir(token, meta) }
    DisposableEffect(modelo, meta.id) {
        onDispose { modelo.cerrar() }
    }
    LaunchedEffect(modelo.exito) {
        if (modelo.exito) {
            importe = ""
            onReservada()
        }
    }

    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text(stringResource(R.string.goals_reserve_for, meta.nombre)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (modelo.exito) Text(stringResource(R.string.goals_reservation_done))
                modelo.errorCarga?.let {
                    Text(mensajeQori(it), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { modelo.abrir(token, meta) }, enabled = !modelo.guardando) {
                        Text(stringResource(R.string.common_retry))
                    }
                }
                if (pendiente != null) {
                    Text(
                        stringResource(
                            R.string.goals_reservation_pending,
                            formato.format(pendiente.importe.toBigDecimal()),
                            meta.moneda
                        )
                    )
                }
                if (cuentas == null && modelo.errorCarga == null) CircularProgressIndicator()
                if (cuentas?.isEmpty() == true && pendiente == null) {
                    Text(stringResource(R.string.goals_no_accounts, meta.moneda))
                }
                if (!cuentas.isNullOrEmpty()) {
                    AccountSelector(
                        label = stringResource(R.string.ui_cuenta),
                        value = modelo.cuentaId.orEmpty(),
                        options = cuentas.associate { it.id to it.name },
                        enabled = !modelo.guardando && pendiente == null,
                        onSelect = modelo::seleccionarCuenta
                    )
                    if (cuenta != null) {
                        // "HU 26 aquí empieza"
                        Text(stringResource(R.string.goals_registered_value, formato.format(cuenta.registeredBalance.toBigDecimal()), cuenta.currency))
                        Text(stringResource(R.string.goals_reserved_value, formato.format(cuenta.reservedBalance.toBigDecimal()), cuenta.currency))
                        Text(stringResource(R.string.account_available_value, formato.format(cuenta.availableBalance.toBigDecimal()), cuenta.currency))
                    }
                    if (pendiente == null) {
                        OutlinedTextField(
                            value = importe,
                            onValueChange = {
                                importe = it
                                modelo.limpiarError()
                            },
                            label = { Text(stringResource(R.string.ui_importe)) },
                            singleLine = true,
                            enabled = !modelo.guardando,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                    }
                }
                modelo.error?.let { Text(mensajeQori(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { modelo.reservar(token, meta, importe) },
                enabled = !modelo.guardando && (pendiente != null || !cuentas.isNullOrEmpty())
            ) {
                val texto = when {
                    modelo.guardando -> R.string.profile_saving
                    pendiente != null -> R.string.ui_reintentar_confirmacion
                    else -> R.string.goals_reserve
                }
                Text(stringResource(texto))
            }
        },
        dismissButton = {
            TextButton(onClick = cerrar, enabled = !modelo.guardando) {
                Text(stringResource(R.string.budget_execution_close))
            }
        }
    )
}
