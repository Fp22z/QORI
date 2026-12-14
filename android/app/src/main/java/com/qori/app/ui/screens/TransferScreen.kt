package com.qori.app.ui.screens

import com.qori.app.ui.TituloQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.EspacioBloque
import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.qori.app.data.model.AccountResponse
import com.qori.app.viewmodel.TransferViewModel

// Compone la pantalla de transferencias con el estado disponible y conecta las acciones del usuario.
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
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(EspacioBloque)
    ) {
        TituloQori(stringResource(R.string.ui_transferir_entre_cuentas))
        if (ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
        modelo.error?.let { Text(mensajeQori(it), color = MaterialTheme.colorScheme.error) }
        if (pendiente != null) {
            Text(stringResource(R.string.transfer_pending_amount, pendiente.amount))
            val origen = modelo.cuentas.firstOrNull { it.id == pendiente.origin }
            val destino = modelo.cuentas.firstOrNull { it.id == pendiente.target }
            if (origen != null && destino != null) Text("${origen.name} → ${destino.name} · ${origen.currency}")
            pendiente.description?.let { Text(it) }
            Button(enabled = !ocupado, onClick = { modelo.verificar(token) }) { Text(stringResource(R.string.ui_verificar_estado)) }
            OutlinedButton(enabled = !ocupado, onClick = { modelo.reintentar(token) }) { Text(stringResource(R.string.ui_reintentar_transferencia)) }
        } else if (modelo.comprobado && modelo.cuentas.isNotEmpty()) {
            val origen = modelo.cuentas.firstOrNull { it.id == origenId }
            val destinos = modelo.cuentas.filter { origen != null && it.id != origen.id && it.currency == origen.currency }
            Text(stringResource(R.string.ui_las_cuentas_de_origen_y_destino_deben_tener_la_m))
            ElegirCuentaTransferencia(stringResource(R.string.ui_origen), origen, modelo.cuentas, !ocupado) {
                origenId = it.id
                destinoId = null
            }
            origen?.let { Text(stringResource(R.string.account_available_value, it.availableBalance, it.currency)) }
            ElegirCuentaTransferencia(stringResource(R.string.ui_destino), destinos.firstOrNull { it.id == destinoId }, destinos, !ocupado) {
                destinoId = it.id
            }
            if (origen != null && destinos.isEmpty()) Text(stringResource(R.string.ui_no_hay_otra_cuenta_activa_con_esta_moneda))
            OutlinedTextField(
                value = importe, onValueChange = { importe = it }, label = { Text(stringResource(R.string.ui_importe)) },
                singleLine = true, enabled = !ocupado, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            OutlinedTextField(
                value = concepto, onValueChange = { concepto = it }, label = { Text(stringResource(R.string.ui_concepto_opcional)) },
                enabled = !ocupado, modifier = Modifier.fillMaxWidth()
            )
            Button(enabled = !ocupado && origen != null && destinoId != null, onClick = { confirmar = true }) {
                Text(stringResource(R.string.ui_guardar))
            }
            if (confirmar) {
                AlertDialog(
                    onDismissRequest = { confirmar = false },
                    title = { Text(stringResource(R.string.ui_confirmar_transferencia)) },
                    text = { Text(stringResource(R.string.ui_se_descontara_el_importe_del_origen_y_se_abonara)) },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmar = false
                            modelo.transferir(token, origenId, destinoId, importe, concepto)
                        }) { Text(stringResource(R.string.ui_transferir)) }
                    },
                    dismissButton = { TextButton(onClick = { confirmar = false }) { Text(stringResource(R.string.profile_back)) } }
                )
            }
        } else if (!ocupado) {
            if (modelo.error == null) Text(stringResource(R.string.ui_necesitas_cuentas_activas_para_transferir))
            TextButton(onClick = { modelo.cargar(token) }) { Text(stringResource(R.string.ui_volver_a_cargar)) }
        }
        TextButton(enabled = !ocupado, onClick = volver) { Text(stringResource(R.string.ui_cancelar)) }
    }
}

// Permite elegir la cuenta de origen o destino de una transferencia.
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
            Text("$titulo: ${seleccion?.let { "${it.name} (${it.currency})" } ?: stringResource(R.string.ui_seleccionar_cuenta)}")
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
