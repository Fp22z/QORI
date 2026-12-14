package com.qori.app.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.Alignment
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.ProgresoQori
import com.qori.app.ui.IconoQori
import com.qori.app.ui.EstadoVacioQori
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.MetaResponse
import com.qori.app.ui.mensajeQori
import com.qori.app.viewmodel.MetasViewModel
import com.qori.app.viewmodel.ReservasMetaViewModel
import java.text.NumberFormat
import java.util.Locale

// "HU 24 aquí empieza"
// Compone la pantalla de metas con el estado disponible y conecta las acciones del usuario.
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun MetasScreen(
    token: String,
    modelo: MetasViewModel,
    reservas: ReservasMetaViewModel,
    volver: () -> Unit
) {
    var metaParaReserva by remember { mutableStateOf<MetaResponse?>(null) }
    var formularioAbierto by remember { mutableStateOf(false) }
    var seleccionada by remember { mutableStateOf<MetaResponse?>(null) }
    var mostrarGuardado by remember { mutableStateOf(false) }
    val lista = modelo.metas
    val error = modelo.errorLista
    val idioma = LocalResources.current.configuration.locales[0]
    val formato = remember(idioma) {
        NumberFormat.getNumberInstance(if (idioma.language == "es") Locale.forLanguageTag("es-PE") else idioma)
            .apply {
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }
    }

    BackHandler { if (!modelo.guardando) volver() }
    LaunchedEffect(token) { modelo.cargar(token) }
    LaunchedEffect(modelo.guardado) {
        if (modelo.guardado) {
            formularioAbierto = false
            mostrarGuardado = true
            modelo.consumirGuardado()
        }
    }

    metaParaReserva?.let { meta ->
        ReservaMetaDialog(
            token = token,
            meta = meta,
            modelo = reservas,
            formato = formato,
            onReservada = { modelo.cargar(token) },
            onCerrar = { metaParaReserva = null }
        )
    }

    if (formularioAbierto) {
        FormularioMeta(token, seleccionada, modelo) { formularioAbierto = false }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TextButton(onClick = volver, enabled = !modelo.guardando) {
                Text(stringResource(R.string.profile_back))
            }
            TituloQori(stringResource(R.string.goals_title))
        }
        item {
            Button(onClick = {
                seleccionada = null
                mostrarGuardado = false
                modelo.limpiarErrorFormulario()
                formularioAbierto = true
            }) { Text(stringResource(R.string.goals_new)) }
        }
        if (mostrarGuardado) item { Text(stringResource(R.string.goals_saved)) }
        when {
            error != null -> item {
                Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { modelo.cargar(token) }) { Text(stringResource(R.string.common_retry)) }
            }
            lista == null -> item { CircularProgressIndicator() }
            lista.isEmpty() -> item { EstadoVacioQori(stringResource(R.string.goals_empty), R.drawable.ic_qori_nav_inicio) }
            else -> items(lista, key = { it.id }) { meta ->
                val tema = MaterialTheme.colorScheme
                val reservado = meta.reservado
                val porcentaje = meta.porcentaje
                TarjetaQori(color = tema.secondaryContainer, relleno = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconoQori(R.drawable.ic_qori_nav_inicio, secundario = true)
                        Text(meta.nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            color = tema.onSecondaryContainer)
                        if (porcentaje != null) {
                            Text("${formato.format(porcentaje)} %", style = MaterialTheme.typography.titleLarge,
                                color = tema.secondary)
                        }
                    }
                    if (reservado != null) Text(
                        stringResource(R.string.goals_reserved_value, formato.format(reservado), meta.moneda),
                        style = MaterialTheme.typography.titleSmall, color = tema.onSecondaryContainer
                    )
                    Text(stringResource(R.string.goals_target_value, formato.format(meta.objetivo), meta.moneda),
                        style = MaterialTheme.typography.bodySmall, color = tema.onSecondaryContainer)
                    if (porcentaje != null) ProgresoQori(porcentaje.toFloat() / 100f, tema.secondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (meta.estado == "ACTIVE") {
                            Button(onClick = {
                                mostrarGuardado = false
                                metaParaReserva = meta
                            }, colors = ButtonDefaults.buttonColors(containerColor = tema.secondary, contentColor = tema.onSecondary)) {
                                Text(stringResource(R.string.goals_reserve))
                            }
                        }
                        if (meta.estado == "ACTIVE" || meta.estado == "PAUSED") {
                            TextButton(onClick = {
                                seleccionada = meta
                                mostrarGuardado = false
                                modelo.limpiarErrorFormulario()
                                formularioAbierto = true
                            }, colors = ButtonDefaults.textButtonColors(contentColor = tema.onSecondaryContainer)) {
                                Text(stringResource(R.string.goals_edit))
                            }
                        }
                    }
                }

            }
        }
    }
}

// Muestra y valida el formulario de creación o edición de una meta.
@Composable
private fun FormularioMeta(
    token: String,
    meta: MetaResponse?,
    modelo: MetasViewModel,
    onCerrar: () -> Unit
) {
    var nombre by rememberSaveable(meta?.id) { mutableStateOf(meta?.nombre.orEmpty()) }
    var objetivo by rememberSaveable(meta?.id) { mutableStateOf(meta?.objetivo?.toPlainString().orEmpty()) }
    var moneda by rememberSaveable(meta?.id) { mutableStateOf(meta?.moneda ?: "PEN") }
    val cerrar = { if (!modelo.guardando) onCerrar() }

    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text(stringResource(if (meta == null) R.string.goals_new else R.string.goals_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = {
                        nombre = it
                        modelo.limpiarErrorFormulario()
                    },
                    label = { Text(stringResource(R.string.profile_name)) },
                    enabled = !modelo.guardando,
                    singleLine = true
                )
                OutlinedTextField(
                    value = objetivo,
                    onValueChange = {
                        objetivo = it
                        modelo.limpiarErrorFormulario()
                    },
                    label = { Text(stringResource(R.string.goals_target)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    enabled = !modelo.guardando,
                    singleLine = true
                )
                if (meta == null) {
                    Text(stringResource(R.string.ui_moneda))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (opcion in listOf("PEN", "USD")) {
                            FilterChip(
                                selected = moneda == opcion,
                                onClick = {
                                    moneda = opcion
                                    modelo.limpiarErrorFormulario()
                                },
                                label = { Text(opcion) },
                                enabled = !modelo.guardando
                            )
                        }
                    }
                } else {
                    Text(stringResource(R.string.field_currency_value, moneda))
                }
                modelo.errorFormulario?.let { Text(mensajeQori(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { modelo.guardar(token, meta, nombre, objetivo, moneda) },
                enabled = !modelo.guardando
            ) {
                Text(stringResource(if (modelo.guardando) R.string.profile_saving else R.string.ui_guardar))
            }
        },
        dismissButton = {
            TextButton(onClick = cerrar, enabled = !modelo.guardando) {
                Text(stringResource(R.string.ui_cancelar))
            }
        }
    )
}
