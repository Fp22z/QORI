package com.qori.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.viewmodel.AlertasViewModel
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// "HU 35 aquí empieza"
// Compone la pantalla de alertas con el estado disponible y conecta las acciones del usuario.
@Composable
internal fun AlertasScreen(token: String, modelo: AlertasViewModel, volver: () -> Unit) {
    BackHandler(onBack = volver)
    LaunchedEffect(token) { modelo.cargar(token) }
    val idioma = LocalResources.current.configuration.locales[0]
    val formato = remember(idioma) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(idioma) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = volver) { Text(stringResource(R.string.agenda_volver)) }
        Text(stringResource(R.string.alertas_titulo), style = MaterialTheme.typography.headlineSmall)
        if (modelo.ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
        modelo.error?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { modelo.cargar(token) }, enabled = !modelo.ocupado) {
                Text(stringResource(R.string.agenda_reintentar))
            }
        }
        if (!modelo.ocupado && modelo.error == null && modelo.avisos.isEmpty()) {
            Text(stringResource(R.string.alertas_vacias))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(modelo.avisos, key = { it.id }) { aviso ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(aviso.categoria ?: stringResource(R.string.reportes_presupuesto))
                        Text(stringResource(R.string.alertas_motivo, aviso.umbral))
                        Text("${aviso.moneda} ${aviso.ejecutado.toPlainString()} / ${aviso.limite.toPlainString()}")
                        val fecha = OffsetDateTime.parse(aviso.fecha).atZoneSameInstant(ZoneId.of("America/Lima"))
                        Text(fecha.format(formato))
                        if (aviso.leida) {
                            Text(stringResource(R.string.alertas_leida))
                        } else {
                            TextButton(onClick = { modelo.marcarLeida(token, aviso.id) }, enabled = !modelo.ocupado) {
                                Text(stringResource(R.string.alertas_marcar))
                            }
                        }
                    }
                }
            }
        }
    }
}
