package com.qori.app.ui.screens

import com.qori.app.ui.ColoresFiltroQori
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import com.qori.app.ui.ProgresoQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.EstadoVacioQori
import com.qori.app.ui.EspacioBloque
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

    Column(verticalArrangement = Arrangement.spacedBy(EspacioBloque)) {
        Text(stringResource(R.string.indicator_title), style = MaterialTheme.typography.titleLarge)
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                val tema = MaterialTheme.colorScheme
                TarjetaQori(color = tema.surfaceContainerLow) {
                    Text(stringResource(R.string.qori_period_net), style = MaterialTheme.typography.labelLarge)
                    Text("${formatoImporte.format(moneda.balance)} ${moneda.moneda}",
                        style = MaterialTheme.typography.titleLarge)
                }
                val escala = maxOf(moneda.ingresos.abs(), moneda.gastos.abs())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TarjetaQori(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ui_ingresos), color = tema.primary, style = MaterialTheme.typography.labelLarge)
                        Text(formatoImporte.format(moneda.ingresos), style = MaterialTheme.typography.titleMedium)
                        if (escala.signum() > 0) ProgresoQori(moneda.ingresos.toFloat() / escala.toFloat())
                    }
                    TarjetaQori(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ui_gastos), color = tema.error, style = MaterialTheme.typography.labelLarge)
                        Text(formatoImporte.format(moneda.gastos), style = MaterialTheme.typography.titleMedium)
                        if (escala.signum() > 0) ProgresoQori(moneda.gastos.toFloat() / escala.toFloat(), tema.error)
                    }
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
                else -> totales.forEach { total ->
                    val importe = total.availableBalance.toBigDecimalOrNull()
                    if (importe != null) {
                        Text("${formato.format(importe)} ${total.currency}",
                            style = MaterialTheme.typography.headlineSmall)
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
