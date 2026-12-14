package com.qori.app.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.Alignment
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import com.qori.app.ui.ColoresFiltroQori
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import com.qori.app.ui.ProgresoQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.EstadoVacioQori
import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import com.qori.app.viewmodel.BalancesViewModel
import com.qori.app.viewmodel.DashboardViewModel
import com.qori.app.viewmodel.PeriodoDashboard
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val formatoFechaIndicador = DateTimeFormatter.ofPattern("dd/MM/uuuu")

@Composable
// "HU 20 aquí empieza"
// Indicadores dashboard y presenta la información en el componente de interfaz.
@OptIn(ExperimentalLayoutApi::class)
internal fun IndicadoresDashboard(token: String, modelo: DashboardViewModel) {
    var menu by remember { mutableStateOf(false) }
    val rango = modelo.rangoConsultado
    val borrador = modelo.rangoPersonalizado
    var monedaElegida by rememberSaveable { mutableStateOf("PEN") }
    val datos = modelo.indicadores?.filter { it.moneda == monedaElegida }
    val idioma = LocalResources.current.configuration.locales[0]
    val formatoImporte = remember(idioma) {
        NumberFormat.getNumberInstance(if (idioma.language == "es") Locale.forLanguageTag("es-PE") else idioma).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    LaunchedEffect(token) { modelo.actualizar(token) }

    TarjetaQori {
        val tema = MaterialTheme.colorScheme
        Text(stringResource(R.string.indicator_title), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box {
                OutlinedButton(onClick = { menu = true }) { Text(etiquetaPeriodo(modelo.periodo)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    PeriodoDashboard.entries.forEach { periodo ->
                        DropdownMenuItem(text = { Text(etiquetaPeriodo(periodo)) }, onClick = {
                            menu = false
                            modelo.seleccionar(token, periodo)
                        })
                    }
                }
            }
            for (moneda in listOf("PEN", "USD")) {
                FilterChip(
                    selected = monedaElegida == moneda,
                    onClick = { monedaElegida = moneda },
                    label = { Text(moneda) },
                    colors = ColoresFiltroQori()
                )
            }
        }
        if (modelo.periodo == PeriodoDashboard.PERSONALIZADO) {
            FechaIndicador(stringResource(R.string.indicator_from), borrador.desde) { modelo.editarRango(borrador.copy(desde = it)) }
            FechaIndicador(stringResource(R.string.indicator_to), borrador.hasta) { modelo.editarRango(borrador.copy(hasta = it)) }
            OutlinedButton(onClick = { modelo.aplicarRango(token) }) { Text(stringResource(R.string.indicator_apply)) }
            modelo.errorFechas?.let { Text(mensajeQori(it), color = MaterialTheme.colorScheme.error) }
        }

        Text(
            stringResource(
                R.string.indicator_range, rango.desde.format(formatoFechaIndicador), rango.hasta.format(formatoFechaIndicador)
            ),
            style = MaterialTheme.typography.bodySmall
        )
        if (modelo.cargando) CircularProgressIndicator()
        modelo.error?.let {
            Text(mensajeQori(it), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { modelo.actualizar(token) }) { Text(stringResource(R.string.common_retry)) }
        }
        if (datos != null) {
            datos.forEach { moneda ->
                val escala = maxOf(moneda.ingresos.abs(), moneda.gastos.abs())
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.ui_ingresos), style = MaterialTheme.typography.labelLarge)
                        Text(formatoImporte.format(moneda.ingresos), style = MaterialTheme.typography.titleMedium,
                            color = tema.primary)
                        if (escala.signum() > 0) ProgresoQori(moneda.ingresos.toFloat() / escala.toFloat())
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.ui_gastos), style = MaterialTheme.typography.labelLarge)
                        Text(formatoImporte.format(moneda.gastos), style = MaterialTheme.typography.titleMedium,
                            color = tema.error)
                        if (escala.signum() > 0) ProgresoQori(moneda.gastos.toFloat() / escala.toFloat(), tema.error)
                    }
                }
                HorizontalDivider(color = tema.outlineVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.qori_period_net), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text("${formatoImporte.format(moneda.balance)} ${moneda.moneda}",
                        style = MaterialTheme.typography.titleSmall)
                }
            }
            if (datos.all { it.movimientos == 0L }) {
                EstadoVacioQori(stringResource(R.string.indicator_empty), R.drawable.ic_qori_nav_movimientos)
            }
        }
    }
}

@Composable
internal fun SaldosInicio(token: String, modelo: BalancesViewModel) {
    val tema = MaterialTheme.colorScheme
    val idioma = LocalResources.current.configuration.locales[0]
    val formato = remember(idioma) {
        NumberFormat.getNumberInstance(idioma).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    LaunchedEffect(token, modelo) { modelo.cargarSaldos(token) }
    DisposableEffect(modelo) { onDispose { modelo.limpiarConsulta() } }
    Card(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = tema.primary, contentColor = tema.onPrimary)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ui_saldo_disponible), style = MaterialTheme.typography.titleMedium)
            val totales = modelo.balances?.totals
            when {
                modelo.error.isNotBlank() -> {
                    Text(mensajeQori(modelo.error))
                    Button(
                        onClick = { modelo.cargarSaldos(token) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tema.onPrimary, contentColor = tema.primary
                        )
                    ) { Text(stringResource(R.string.common_retry)) }
                }
                totales == null -> CircularProgressIndicator(color = tema.onPrimary)
                totales.isEmpty() -> Text(stringResource(R.string.ui_todavia_no_tienes_cuentas))
                else -> {
                    val principal = totales.first()
                    principal.availableBalance.toBigDecimalOrNull()?.let { importe ->
                        Text("${formato.format(importe)} ${principal.currency}",
                            style = MaterialTheme.typography.headlineLarge)
                    }
                    for (total in totales.drop(1)) {
                        total.availableBalance.toBigDecimalOrNull()?.let { importe ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = tema.onPrimary.copy(alpha = 0.13f),
                                contentColor = tema.onPrimary
                            ) {
                                Text("${formato.format(importe)} ${total.currency}",
                                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

// Obtiene la etiqueta traducida del período del dashboard.
@Composable
private fun etiquetaPeriodo(periodo: PeriodoDashboard): String = stringResource(
    when (periodo) {
        PeriodoDashboard.MES_ACTUAL -> R.string.indicator_current_month
        PeriodoDashboard.MES_ANTERIOR -> R.string.indicator_previous_month
        PeriodoDashboard.PERSONALIZADO -> R.string.indicator_custom
    }
)

// Presenta la fecha del indicador y permite cambiarla mediante la acción recibida.
@Composable
private fun FechaIndicador(etiqueta: String, fecha: LocalDate, seleccionar: (LocalDate) -> Unit) {
    val seleccionarFecha = rememberSelectorFecha()
    OutlinedButton(onClick = { seleccionarFecha(fecha, seleccionar) }) {
        Text("$etiqueta: ${fecha.format(formatoFechaIndicador)}")
    }
}
