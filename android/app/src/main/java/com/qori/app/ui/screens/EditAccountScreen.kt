package com.qori.app.ui.screens

import com.qori.app.ui.TituloQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.EspacioBloque
import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.qori.app.viewmodel.EditAccountViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// Compone la pantalla de edición de cuentas con el estado disponible y conecta las acciones del usuario.
@Composable
internal fun EditAccountScreen(
    token: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    editAccountViewModel: EditAccountViewModel
) {
    val cuenta = editAccountViewModel.cuenta
    val cargando = editAccountViewModel.cargando
    val ocupado = editAccountViewModel.guardando || editAccountViewModel.guardado
    val error = editAccountViewModel.error

    LaunchedEffect(token) { editAccountViewModel.cargar(token) }
    LaunchedEffect(editAccountViewModel.guardado) {
        if (editAccountViewModel.guardado) {
            onSaved()
            editAccountViewModel.consumirGuardado()
        }
    }
    val cancelar = {
        if (!editAccountViewModel.guardando && !editAccountViewModel.guardado) onBack()
    }
    BackHandler(onBack = cancelar)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(EspacioBloque)
    ) {
        TituloQori(stringResource(R.string.ui_editar_cuenta))
        if (cargando) {
            CircularProgressIndicator()
        }
        if (error != null) {
            Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
        }

        if (cuenta != null) {
            var nombre by remember(cuenta.id) { mutableStateOf(cuenta.name) }
            var tipo by remember(cuenta.id) { mutableStateOf(cuenta.type) }
            var menuAbierto by remember { mutableStateOf(false) }
            val apertura = remember(cuenta.openingOn) {
                LocalDate.parse(cuenta.openingOn).format(DateTimeFormatter.ofPattern("dd/MM/uuuu"))
            }

            OutlinedTextField(
                value = nombre,
                onValueChange = { nombre = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.profile_name)) },
                enabled = !ocupado,
                singleLine = true
            )

            Box {
                OutlinedButton(onClick = { menuAbierto = true }, enabled = !ocupado) {
                    Text(stringResource(R.string.account_type_value, etiquetaTipoCuenta(tipo)))
                }
                DropdownMenu(expanded = menuAbierto && !ocupado, onDismissRequest = { menuAbierto = false }) {
                    editAccountViewModel.tipos.keys.forEach { valor ->
                        DropdownMenuItem(
                            text = { Text(etiquetaTipoCuenta(valor)) },
                            onClick = {
                                tipo = valor
                                menuAbierto = false
                            }
                        )
                    }
                }
            }

            Text(stringResource(R.string.field_currency_value, cuenta.currency))
            Text(stringResource(R.string.account_opened, apertura))
            Button(
                onClick = { editAccountViewModel.guardar(token, nombre, tipo) },
                enabled = !ocupado
            ) {
                Text(if (ocupado) stringResource(R.string.profile_saving) else stringResource(R.string.profile_save))
            }
        } else if (!cargando && error != null) {
            TextButton(onClick = { editAccountViewModel.cargar(token) }) { Text(stringResource(R.string.common_retry)) }
        }

        TextButton(onClick = cancelar, enabled = !ocupado) { Text(stringResource(R.string.ui_cancelar)) }
    }
}

// Obtiene la etiqueta visible para el tipo de cuenta indicado.
@Composable
private fun etiquetaTipoCuenta(tipo: String): String = stringResource(
    when (tipo) {
        "CASH" -> R.string.ui_efectivo
        "BANK" -> R.string.ui_banco
        else -> R.string.ui_billetera_digital
    }
)
