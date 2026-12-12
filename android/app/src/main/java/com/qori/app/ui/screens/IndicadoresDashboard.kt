package com.qori.app.ui.screens

import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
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

    Spacer(Modifier.height(24.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.indicator_title), style = MaterialTheme.typography.headlineSmall)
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
                    label = { Text(moneda) }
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
            if (datos.all { it.movimientos == 0L }) Text(stringResource(R.string.indicator_empty))
            datos.forEach { moneda ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(moneda.moneda, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.indicator_income, formatoImporte.format(moneda.ingresos)))
                        Text(stringResource(R.string.indicator_expense, formatoImporte.format(moneda.gastos)))
                        Text(stringResource(R.string.indicator_net, formatoImporte.format(moneda.balance)))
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
    val contexto = LocalContext.current
    var dialogo by remember { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(Unit) { onDispose { dialogo?.dismiss() } }
    OutlinedButton(onClick = {
        dialogo = DatePickerDialog(
            contexto, { _, anio, mes, dia -> seleccionar(LocalDate.of(anio, mes + 1, dia)) },
            fecha.year, fecha.monthValue - 1, fecha.dayOfMonth
        ).also { it.show() }
    }) { Text("$etiqueta: ${fecha.format(formatoFechaIndicador)}") }
}
