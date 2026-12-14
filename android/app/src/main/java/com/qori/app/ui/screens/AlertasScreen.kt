package com.qori.app.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.ProgresoQori
import com.qori.app.ui.EstadoVacioQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.EspacioBloque
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(EspacioBloque)
    ) {
        item {
            TextButton(onClick = volver) { Text(stringResource(R.string.agenda_volver)) }
            TituloQori(stringResource(R.string.alertas_titulo))
        }
        if (modelo.ocupado) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        modelo.error?.let { error ->
            item {
                Column {
                    Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { modelo.cargar(token) }, enabled = !modelo.ocupado) {
                        Text(stringResource(R.string.agenda_reintentar))
                    }
                }
            }
        }
        if (!modelo.ocupado && modelo.error == null && modelo.avisos.isEmpty()) {
            item { EstadoVacioQori(stringResource(R.string.alertas_vacias), R.drawable.ic_qori_archivo) }
        }
        items(modelo.avisos, key = { it.id }) { aviso ->
            val tema = MaterialTheme.colorScheme
            TarjetaQori(color = if (aviso.leida) tema.surface else tema.tertiaryContainer) {
                Text(aviso.categoria ?: stringResource(R.string.reportes_presupuesto),
                    style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.alertas_motivo, aviso.umbral))
                Text("${aviso.moneda} ${aviso.ejecutado.toPlainString()} / ${aviso.limite.toPlainString()}",
                    style = MaterialTheme.typography.titleLarge)
                if (aviso.limite.signum() > 0) {
                    ProgresoQori(aviso.ejecutado.toFloat() / aviso.limite.toFloat(), tema.tertiary)
                }
                val fecha = OffsetDateTime.parse(aviso.fecha).atZoneSameInstant(ZoneId.of("America/Lima"))
                Text(fecha.format(formato), style = MaterialTheme.typography.bodySmall)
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
