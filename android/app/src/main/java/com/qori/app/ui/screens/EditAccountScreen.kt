package com.qori.app.ui.screens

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
import androidx.compose.ui.unit.dp
import com.qori.app.viewmodel.EditAccountViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Editar cuenta", style = MaterialTheme.typography.headlineSmall)
        if (cargando) {
            CircularProgressIndicator()
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error)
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
                label = { Text("Nombre") },
                enabled = !ocupado,
                singleLine = true
            )

            Box {
                OutlinedButton(onClick = { menuAbierto = true }, enabled = !ocupado) {
                    Text("Tipo: ${editAccountViewModel.tipos.getValue(tipo)}")
                }
                DropdownMenu(expanded = menuAbierto && !ocupado, onDismissRequest = { menuAbierto = false }) {
                    editAccountViewModel.tipos.forEach { (valor, etiqueta) ->
                        DropdownMenuItem(
                            text = { Text(etiqueta) },
                            onClick = {
                                tipo = valor
                                menuAbierto = false
                            }
                        )
                    }
                }
            }

            Text("Moneda: ${cuenta.currency}")
            Text("Fecha de apertura: $apertura")
            Button(
                onClick = { editAccountViewModel.guardar(token, nombre, tipo) },
                enabled = !ocupado
            ) {
                Text(if (ocupado) "Guardando…" else "Guardar cambios")
            }
        } else if (!cargando && error != null) {
            TextButton(onClick = { editAccountViewModel.cargar(token) }) { Text("Reintentar") }
        }

        TextButton(onClick = cancelar, enabled = !ocupado) { Text("Cancelar") }
    }
}
