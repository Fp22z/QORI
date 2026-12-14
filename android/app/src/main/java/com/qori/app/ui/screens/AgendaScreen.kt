package com.qori.app.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.CardDefaults
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.EspacioBloque
import com.qori.app.ui.EstadoVacioQori
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.RegistroAgenda
import com.qori.app.viewmodel.AgendaViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// "HU 34 aquí empieza"
// Compone la pantalla de agenda con el estado disponible y conecta las acciones del usuario.
@Composable
internal fun AgendaScreen(token: String, modelo: AgendaViewModel, volver: () -> Unit) {
    var crear by remember { mutableStateOf(false) }
    var dia by remember(modelo.mes) { mutableStateOf<Int?>(null) }
    var detalle by remember { mutableStateOf<RegistroAgenda?>(null) }
    val idioma = LocalResources.current.configuration.locales[0]
    val formato = remember(idioma) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(idioma) }
    LaunchedEffect(token) { modelo.cargar(token) }
    BackHandler(onBack = volver)

    val porDia = modelo.registros.groupBy(RegistroAgenda::fecha)
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(EspacioBloque)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = volver) { Text(stringResource(R.string.agenda_volver)) }
                TituloQori(stringResource(R.string.agenda_titulo))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { modelo.cargar(token, modelo.mes.minusMonths(1)) }, enabled = !modelo.ocupado) {
                        Text(stringResource(R.string.agenda_anterior))
                    }
                    TextButton(
                        onClick = { modelo.cargar(token, modelo.mes.plusMonths(1)) },
                        enabled = !modelo.ocupado && modelo.puedeAvanzar()
                    ) { Text(stringResource(R.string.agenda_siguiente)) }
                }
                Text(modelo.mes.format(DateTimeFormatter.ofPattern("LLLL yyyy", idioma)), style = MaterialTheme.typography.titleMedium)
                Button(onClick = { modelo.limpiarError(); crear = true }, enabled = !modelo.ocupado) {
                    Text(stringResource(R.string.agenda_programar))
                }
                if (modelo.ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!crear && detalle == null) {
                    modelo.error?.let {
                        Text(stringResource(it), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { modelo.cargar(token) }, enabled = !modelo.ocupado) {
                            Text(stringResource(R.string.agenda_reintentar))
                        }
                    }
                }
            }
        }
        item {
            TarjetaQori {
                CalendarioAgenda(
                    mes = modelo.mes,
                    diasConMovimientos = porDia.keys.map { LocalDate.parse(it).dayOfMonth }.toSet(),
                    seleccionado = dia,
                    idioma = idioma
                ) { elegido -> dia = if (dia == elegido) null else elegido }
            }
            if (dia != null) TextButton(onClick = { dia = null }) {
                Text(stringResource(R.string.agenda_todos_los_dias))
            }
            if (porDia.isEmpty() && !modelo.ocupado && modelo.error == null) {
                EstadoVacioQori(stringResource(R.string.agenda_vacia), R.drawable.ic_qori_nav_planificar)
            } else if (dia != null && modelo.mes.atDay(dia ?: 1).toString() !in porDia) {
                Text(stringResource(R.string.agenda_dia_vacio))
            }
        }
        porDia.filterKeys { dia == null || LocalDate.parse(it).dayOfMonth == dia }
            .forEach { (fecha, registros) ->
                item(key = fecha) {
                    Text(LocalDate.parse(fecha).format(formato), style = MaterialTheme.typography.titleSmall)
                }
                items(registros, key = { it.id }) { registro ->
                    val tema = MaterialTheme.colorScheme
                    val color = when {
                        estadoAgenda(registro) == R.string.agenda_pendiente_vencida -> tema.tertiaryContainer
                        registro.estado == "CONFIRMED" -> tema.primaryContainer
                        else -> tema.surface
                    }
                    Card(onClick = { modelo.limpiarError(); detalle = registro },
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = color)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(registro.descripcion?.takeIf { it.isNotBlank() } ?: registro.categoria ?: stringResource(R.string.agenda_transferencia),
                                style = MaterialTheme.typography.titleMedium)
                            Text("${registro.moneda} ${registro.importe}")
                            Text(stringResource(estadoAgenda(registro)))
                        }
                    }
                }
            }
    }
    if (crear) ProgramacionDialog(token, modelo) { crear = false; modelo.limpiarError() }
    detalle?.let { registro ->
        DetalleAgendaDialog(
            registro = registro,
            fecha = LocalDate.parse(registro.fecha).format(formato),
            ocupado = modelo.ocupado,
            error = modelo.error,
            revisar = { confirmar -> modelo.revisar(token, registro.id, confirmar) { detalle = null } },
            cerrar = { detalle = null; modelo.limpiarError() }
        )
    }
}

// "HU 33 aquí empieza"
// Obtiene los detalles de agenda dialog y presenta la información en el componente de interfaz.
@Composable
private fun DetalleAgendaDialog(
    registro: RegistroAgenda, fecha: String, ocupado: Boolean, error: Int?,
    revisar: (Boolean) -> Unit, cerrar: () -> Unit
) {
    val pendiente = registro.estado == "PENDING"
    val vencio = LocalDate.parse(registro.fecha) <= LocalDate.now(ZoneId.of("America/Lima"))
    AlertDialog(
        onDismissRequest = { if (!ocupado) cerrar() },
        title = { Text(stringResource(estadoAgenda(registro))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val programada = registro.fecha_programada
                if (programada != null) {
                    val formato = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                        .withLocale(LocalResources.current.configuration.locales[0])
                    Text(stringResource(R.string.agenda_fecha_programada, LocalDate.parse(programada).format(formato)))
                    if (registro.estado == "CONFIRMED") Text(stringResource(R.string.agenda_fecha_efectiva, fecha))
                    else if (vencio && pendiente) {
                        val hoy = LocalDate.now(ZoneId.of("America/Lima")).format(formato)
                        Text(stringResource(R.string.agenda_fecha_efectiva_confirmar, hoy))
                    }
                } else Text(fecha)
                val tipo = when (registro.tipo) {
                    "INCOME" -> R.string.agenda_ingreso
                    "TRANSFER" -> R.string.agenda_transferencia
                    else -> R.string.agenda_gasto
                }
                Text(stringResource(tipo))
                Text("${registro.moneda} ${registro.importe}")
                Text(registro.cuenta)
                registro.categoria?.let { Text(it) }
                registro.descripcion?.takeIf { it.isNotBlank() }?.let { Text(it) }
                if (pendiente && !vencio) Text(stringResource(R.string.agenda_fecha_pendiente))
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (pendiente) Button(onClick = { revisar(true) }, enabled = vencio && !ocupado) {
                Text(stringResource(R.string.agenda_confirmar))
            } else TextButton(onClick = cerrar) { Text(stringResource(R.string.agenda_cerrar)) }
        },
        dismissButton = {
            if (pendiente) Row {
                TextButton(onClick = cerrar, enabled = !ocupado) { Text(stringResource(R.string.agenda_cerrar)) }
                TextButton(onClick = { revisar(false) }, enabled = !ocupado) {
                    Text(stringResource(R.string.agenda_descartar))
                }
            }
        }
    )
}

// Convierte el estado de la agenda en el texto que se presenta al usuario.
private fun estadoAgenda(registro: RegistroAgenda) = when (registro.estado) {
    "CONFIRMED" -> R.string.agenda_confirmado
    "SKIPPED" -> R.string.agenda_descartado
    "PENDING" -> if (LocalDate.parse(registro.fecha) < LocalDate.now(ZoneId.of("America/Lima")))
        R.string.agenda_pendiente_vencida else R.string.agenda_pendiente
    else -> R.string.agenda_pendiente
}
