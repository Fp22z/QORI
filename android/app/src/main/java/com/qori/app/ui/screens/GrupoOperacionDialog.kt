package com.qori.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.DeudaGrupo
import com.qori.app.data.model.DetalleGrupo
import com.qori.app.data.model.ParticipanteGrupo
import com.qori.app.data.model.RecepcionGrupo
import com.qori.app.viewmodel.GruposViewModel
import java.util.UUID

// Grupo operacion dialog y presenta la información en el componente de interfaz.
@Composable
internal fun GrupoOperacionDialog(
    token: String,
    accion: AccionGrupo,
    grupo: DetalleGrupo?,
    deuda: DeudaGrupo?,
    recepcion: RecepcionGrupo?,
    modelo: GruposViewModel,
    cerrar: () -> Unit
) {
    val esMovimiento = accion == AccionGrupo.GASTO || accion == AccionGrupo.LIQUIDAR || accion == AccionGrupo.RECIBIR
    val moneda = when (accion) {
        AccionGrupo.LIQUIDAR -> deuda?.moneda
        AccionGrupo.RECIBIR -> recepcion?.moneda
        else -> null
    }

    var texto by rememberSaveable(accion) { mutableStateOf("") }
    var importe by rememberSaveable(accion) { mutableStateOf(if (accion == AccionGrupo.LIQUIDAR) deuda?.importe?.toPlainString().orEmpty() else "") }
    var cuenta by rememberSaveable(accion) { mutableStateOf("") }
    var categoria by rememberSaveable(accion) { mutableStateOf("") }
    var manual by rememberSaveable(accion) { mutableStateOf(false) }
    val solicitud = rememberSaveable(accion) { UUID.randomUUID().toString() }
    val activos = grupo?.participantes.orEmpty().filter { it.estado == "ACTIVE" }
    val cuotas = remember(grupo?.id) {
        mutableStateMapOf<String, String>().apply { activos.forEach { put(it.id, "") } }
    }
    val cerrarSiLibre = { if (!modelo.guardando) cerrar() }
    val titulo = when (accion) {
        AccionGrupo.CREAR -> R.string.group_new
        AccionGrupo.INVITAR -> R.string.group_invite
        AccionGrupo.GASTO -> R.string.group_add_expense
        AccionGrupo.LIQUIDAR -> R.string.group_settle
        AccionGrupo.RECIBIR -> R.string.group_confirm_receipt
    }

    LaunchedEffect(token, accion, moneda) {
        if (esMovimiento) modelo.cargarOpciones(token, accion == AccionGrupo.RECIBIR, moneda)
    }

    AlertDialog(
        onDismissRequest = cerrarSiLibre,
        title = { Text(stringResource(titulo)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (accion in listOf(AccionGrupo.CREAR, AccionGrupo.INVITAR, AccionGrupo.GASTO)) {
                    val etiqueta = when (accion) {
                        AccionGrupo.INVITAR -> R.string.profile_email
                        AccionGrupo.GASTO -> R.string.group_description
                        else -> R.string.profile_name
                    }
                    OutlinedTextField(
                        value = texto,
                        onValueChange = { texto = it },
                        label = { Text(stringResource(etiqueta)) },
                        enabled = !modelo.guardando,
                        singleLine = true,
                        keyboardOptions = if (accion == AccionGrupo.INVITAR) KeyboardOptions(keyboardType = KeyboardType.Email)
                        else KeyboardOptions.Default
                    )
                }
                if (esMovimiento) {
                    Text(stringResource(R.string.group_virtual_notice))
                    modelo.errorOpciones?.let {
                        Text(stringResource(it), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { modelo.cargarOpciones(token, accion == AccionGrupo.RECIBIR, moneda) }) {
                            Text(stringResource(R.string.common_retry))
                        }
                    }
                    val cuentas = modelo.cuentas
                    val categorias = modelo.categorias
                    if (cuentas == null || categorias == null) {
                        if (modelo.errorOpciones == null) CircularProgressIndicator()
                    } else if (cuentas.isEmpty() || categorias.isEmpty()) {
                        Text(stringResource(R.string.group_no_options))
                    } else {
                        AccountSelector(
                            label = stringResource(R.string.ui_cuenta),
                            value = cuenta,
                            options = cuentas.associate { it.id to "${it.name} · ${it.currency}" },
                            enabled = !modelo.guardando,
                            onSelect = { cuenta = it }
                        )
                        AccountSelector(
                            label = stringResource(R.string.ui_categoria),
                            value = categoria,
                            options = categorias.associate { it.id to it.name },
                            enabled = !modelo.guardando,
                            onSelect = { categoria = it }
                        )
                    }
                    if (accion != AccionGrupo.RECIBIR) {
                        OutlinedTextField(
                            value = importe,
                            onValueChange = { importe = it },
                            label = { Text(stringResource(R.string.ui_importe)) },
                            enabled = !modelo.guardando,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                    } else if (recepcion != null) {
                        Text("${recepcion.importe.toPlainString()} ${recepcion.moneda}")
                    }
                }
                if (accion == AccionGrupo.GASTO) {
                    SelectorCuotas(activos, cuotas, manual, !modelo.guardando) { manual = it }
                }
                modelo.errorOperacion?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !modelo.guardando && (!esMovimiento ||
                    (!modelo.cuentas.isNullOrEmpty() && !modelo.categorias.isNullOrEmpty())),
                onClick = {
                    when (accion) {
                        AccionGrupo.CREAR -> modelo.crear(token, texto, solicitud)
                        AccionGrupo.INVITAR -> modelo.invitar(token, texto)
                        AccionGrupo.GASTO -> modelo.guardarGasto(token, cuenta, categoria, texto, importe, cuotas.toMap(), manual, solicitud)
                        AccionGrupo.LIQUIDAR -> deuda?.let { modelo.liquidar(token, it, cuenta, categoria, importe, solicitud) }
                        AccionGrupo.RECIBIR -> recepcion?.let { modelo.recibir(token, it, cuenta, categoria) }
                    }
                }
            ) { Text(stringResource(if (modelo.guardando) R.string.profile_saving else R.string.ui_confirmar)) }
        },
        dismissButton = {
            TextButton(onClick = cerrarSiLibre, enabled = !modelo.guardando) { Text(stringResource(R.string.ui_cancelar)) }
        }
    )
}

// "HU 29 aquí empieza"
// Presenta las opciones de cuotas y comunica la selección al diálogo.
@Composable
private fun SelectorCuotas(
    miembros: List<ParticipanteGrupo>,
    cuotas: MutableMap<String, String>,
    manual: Boolean,
    habilitado: Boolean,
    seleccionarManual: (Boolean) -> Unit
) {
    Text(stringResource(R.string.group_split))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!manual, { seleccionarManual(false) }, { Text(stringResource(R.string.group_equal)) }, enabled = habilitado)
        FilterChip(manual, { seleccionarManual(true) }, { Text(stringResource(R.string.group_manual)) }, enabled = habilitado)
    }
    miembros.forEach { miembro ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = miembro.id in cuotas,
                onCheckedChange = { if (it) cuotas[miembro.id] = "" else cuotas.remove(miembro.id) },
                enabled = habilitado
            )
            Text(miembro.nombre)
        }
        if (manual && miembro.id in cuotas) {
            OutlinedTextField(
                value = cuotas[miembro.id].orEmpty(),
                onValueChange = { cuotas[miembro.id] = it },
                label = { Text(stringResource(R.string.group_share, miembro.nombre)) },
                enabled = habilitado,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        }
    }
}

