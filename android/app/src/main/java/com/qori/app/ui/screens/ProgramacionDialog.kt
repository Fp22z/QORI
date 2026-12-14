package com.qori.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.viewmodel.AgendaViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// "HU 32 aquí empieza"
// Programación dialog y presenta la información en el componente de interfaz.
@Composable
internal fun ProgramacionDialog(token: String, modelo: AgendaViewModel, cerrar: () -> Unit) {
    var tipo by rememberSaveable { mutableStateOf("EXPENSE") }
    var cuenta by rememberSaveable { mutableStateOf<String?>(null) }
    var categoria by rememberSaveable { mutableStateOf<String?>(null) }
    var frecuencia by rememberSaveable { mutableStateOf("MONTHLY") }
    var importe by rememberSaveable { mutableStateOf("") }
    var fecha by rememberSaveable { mutableStateOf(LocalDate.now(ZoneId.of("America/Lima")).toString()) }
    var descripcion by rememberSaveable { mutableStateOf("") }

    val seleccionarFecha = rememberSelectorFecha()
    val formatoFecha = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(LocalResources.current.configuration.locales[0])
    val hoy = LocalDate.now(ZoneId.of("America/Lima"))
    val fechaElegida = LocalDate.parse(fecha)
    LaunchedEffect(token, tipo) { modelo.cargarOpciones(token, tipo) }
    AlertDialog(
        onDismissRequest = { if (!modelo.ocupado) cerrar() },
        title = { Text(stringResource(R.string.agenda_programar)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val tipos = listOf(
                    "INCOME" to stringResource(R.string.agenda_ingreso), "EXPENSE" to stringResource(R.string.agenda_gasto)
                )
                val frecuencias = listOf(
                    "DAILY" to stringResource(R.string.agenda_diaria),
                    "WEEKLY" to stringResource(R.string.agenda_semanal),
                    "MONTHLY" to stringResource(R.string.agenda_mensual),
                    "YEARLY" to stringResource(R.string.agenda_anual)
                )
                OpcionAgenda(stringResource(R.string.agenda_tipo), tipo, tipos, !modelo.ocupado) {
                    tipo = it
                    categoria = null
                }
                OpcionAgenda(
                    stringResource(R.string.agenda_cuenta), cuenta,
                    modelo.cuentas.map { it.id to "${it.name} · ${it.currency}" }, !modelo.ocupado
                ) { cuenta = it }
                OpcionAgenda(
                    stringResource(R.string.agenda_categoria), categoria,
                    modelo.categorias.map { it.id to it.name }, !modelo.ocupado
                ) { categoria = it }
                OpcionAgenda(
                    stringResource(R.string.agenda_frecuencia), frecuencia, frecuencias, !modelo.ocupado
                ) { frecuencia = it }
                if (!modelo.ocupado && (modelo.cuentas.isEmpty() || modelo.categorias.isEmpty())) {
                    Text(stringResource(R.string.agenda_sin_opciones))
                    TextButton(onClick = { modelo.cargarOpciones(token, tipo) }) {
                        Text(stringResource(R.string.agenda_reintentar))
                    }
                }
                OutlinedTextField(
                    value = importe, onValueChange = { importe = it }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = { Text(stringResource(R.string.agenda_importe)) }
                )
                Text(stringResource(R.string.agenda_fecha))
                OutlinedButton(
                    enabled = !modelo.ocupado,
                    onClick = { seleccionarFecha(fechaElegida, hoy, hoy.plusDays(366)) { fecha = it.toString() } }
                ) { Text(fechaElegida.format(formatoFecha)) }
                OutlinedTextField(
                    value = descripcion, onValueChange = { descripcion = it },
                    label = { Text(stringResource(R.string.agenda_descripcion)) }
                )
                modelo.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                onClick = { modelo.programar(token, cuenta, categoria, tipo, importe, descripcion, fecha, frecuencia, cerrar) },
                enabled = !modelo.ocupado && cuenta != null && categoria != null
            ) { Text(stringResource(R.string.agenda_guardar)) }
        },
        dismissButton = {
            TextButton(onClick = cerrar, enabled = !modelo.ocupado) { Text(stringResource(R.string.agenda_cerrar)) }
        }
    )
}

// Presenta una opción de programación de agenda y permite seleccionarla.
@Composable
internal fun OpcionAgenda(
    etiqueta: String, seleccion: String?, opciones: List<Pair<String, String>>,
    habilitada: Boolean, elegir: (String) -> Unit
) {
    var abierto by remember { mutableStateOf(false) }
    Column {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium)
        TextButton(onClick = { abierto = true }, enabled = habilitada && opciones.isNotEmpty()) {
            Text(opciones.firstOrNull { it.first == seleccion }?.second ?: stringResource(R.string.agenda_elegir))
        }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEach { (id, nombre) ->
                DropdownMenuItem(text = { Text(nombre) }, onClick = { elegir(id); abierto = false })
            }
        }
    }
}
