package com.qori.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.data.model.AccountResponse
import com.qori.app.viewmodel.TransferViewModel

@Composable
internal fun TransferScreen(token: String, onBack: () -> Unit, onSaved: () -> Unit, modelo: TransferViewModel) {
    var origenId by remember { mutableStateOf<String?>(null) }
    var destinoId by remember { mutableStateOf<String?>(null) }
    var importe by remember { mutableStateOf("") }
    var concepto by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf(false) }
    val pendiente = modelo.pendiente
    val ocupado = modelo.ocupado || modelo.guardado
    val volver = { if (!modelo.ocupado && !modelo.guardado) onBack() }

    LaunchedEffect(token) { modelo.cargar(token) }
    LaunchedEffect(modelo.guardado) { if (modelo.guardado) onSaved() }
    BackHandler(onBack = volver)

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Transferir entre cuentas", style = MaterialTheme.typography.headlineSmall)
        if (ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
        modelo.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (pendiente != null) {
            Text("Hay una transferencia pendiente por ${pendiente.amount}.")
            val origen = modelo.cuentas.firstOrNull { it.id == pendiente.origin }
            val destino = modelo.cuentas.firstOrNull { it.id == pendiente.target }
            if (origen != null && destino != null) Text("${origen.name} → ${destino.name} · ${origen.currency}")
            pendiente.description?.let { Text(it) }
            Button(enabled = !ocupado, onClick = { modelo.verificar(token) }) { Text("Verificar estado") }
            OutlinedButton(enabled = !ocupado, onClick = { modelo.reintentar(token) }) { Text("Reintentar transferencia") }
        } else if (modelo.comprobado && modelo.cuentas.isNotEmpty()) {
            val origen = modelo.cuentas.firstOrNull { it.id == origenId }
            val destinos = modelo.cuentas.filter { origen != null && it.id != origen.id && it.currency == origen.currency }
            Text("Las cuentas de origen y destino deben tener la misma moneda.")
            ElegirCuentaTransferencia("Origen", origen, modelo.cuentas, !ocupado) {
                origenId = it.id
                destinoId = null
            }
            origen?.let { Text("Disponible: ${it.availableBalance} ${it.currency}") }
            ElegirCuentaTransferencia("Destino", destinos.firstOrNull { it.id == destinoId }, destinos, !ocupado) {
                destinoId = it.id
            }
            if (origen != null && destinos.isEmpty()) Text("No hay otra cuenta activa con esta moneda.")
            OutlinedTextField(
                value = importe, onValueChange = { importe = it }, label = { Text("Importe") },
                singleLine = true, enabled = !ocupado, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            OutlinedTextField(
                value = concepto, onValueChange = { concepto = it }, label = { Text("Concepto (opcional)") },
                enabled = !ocupado, modifier = Modifier.fillMaxWidth()
            )
            Button(enabled = !ocupado && origen != null && destinoId != null, onClick = { confirmar = true }) {
                Text("Guardar")
            }
            if (confirmar) {
                AlertDialog(
                    onDismissRequest = { confirmar = false },
                    title = { Text("Confirmar transferencia") },
                    text = { Text("Se descontará el importe del origen y se abonará al destino.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmar = false
                            modelo.transferir(token, origenId, destinoId, importe, concepto)
                        }) { Text("Transferir") }
                    },
                    dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Volver") } }
                )
            }
        } else if (!ocupado) {
            if (modelo.error == null) Text("Necesitas cuentas activas para transferir.")
            TextButton(onClick = { modelo.cargar(token) }) { Text("Volver a cargar") }
        }
        TextButton(enabled = !ocupado, onClick = volver) { Text("Cancelar") }
    }
}

@Composable
private fun ElegirCuentaTransferencia(
    titulo: String,
    seleccion: AccountResponse?,
    opciones: List<AccountResponse>,
    habilitado: Boolean,
    elegir: (AccountResponse) -> Unit
) {
    var desplegado by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { desplegado = true }, enabled = habilitado && opciones.isNotEmpty()) {
            Text("$titulo: ${seleccion?.let { "${it.name} (${it.currency})" } ?: "Seleccionar cuenta"}")
        }
        DropdownMenu(expanded = desplegado && habilitado, onDismissRequest = { desplegado = false }) {
            opciones.forEach { cuenta ->
                DropdownMenuItem(text = { Text("${cuenta.name} (${cuenta.currency})") }, onClick = {
                    desplegado = false
                    elegir(cuenta)
                })
            }
        }
    }
}
