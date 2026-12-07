package com.qori.app.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.qori.app.viewmodel.DashboardViewModel
import com.qori.app.viewmodel.PeriodoDashboard
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val formatoFechaIndicador = DateTimeFormatter.ofPattern("dd/MM/uuuu")

@Composable
internal fun IndicadoresDashboard(token: String, modelo: DashboardViewModel) {
    var menu by remember { mutableStateOf(false) }
    val rango = modelo.rangoConsultado
    val borrador = modelo.rangoPersonalizado
    val datos = modelo.indicadores
    val formatoImporte = remember {
        NumberFormat.getNumberInstance(Locale.forLanguageTag("es-PE")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    LaunchedEffect(token) { modelo.actualizar(token) }

    Spacer(Modifier.height(24.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Indicadores del periodo", style = MaterialTheme.typography.headlineSmall)
        Box {
            OutlinedButton(onClick = { menu = true }) { Text(modelo.periodo.etiqueta) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                PeriodoDashboard.entries.forEach { periodo ->
                    DropdownMenuItem(text = { Text(periodo.etiqueta) }, onClick = {
                        menu = false
                        modelo.seleccionar(token, periodo)
                    })
                }
            }
        }
        if (modelo.periodo == PeriodoDashboard.PERSONALIZADO) {
            FechaIndicador("Desde", borrador.desde) { modelo.editarRango(borrador.copy(desde = it)) }
            FechaIndicador("Hasta", borrador.hasta) { modelo.editarRango(borrador.copy(hasta = it)) }
            OutlinedButton(onClick = { modelo.aplicarRango(token) }) { Text("Aplicar rango") }
            modelo.errorFechas?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        Text(
            "Periodo consultado: ${rango.desde.format(formatoFechaIndicador)} – ${rango.hasta.format(formatoFechaIndicador)}",
            style = MaterialTheme.typography.bodySmall
        )
        if (modelo.cargando) CircularProgressIndicator()
        modelo.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { modelo.actualizar(token) }) { Text("Reintentar") }
        }
        if (datos != null) {
            if (datos.all { it.movimientos == 0L }) Text("No hay movimientos confirmados en este periodo.")
            datos.forEach { moneda ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(moneda.moneda, style = MaterialTheme.typography.titleMedium)
                        Text("Ingresos: ${formatoImporte.format(moneda.ingresos)}")
                        Text("Gastos: ${formatoImporte.format(moneda.gastos)}")
                        Text("Balance del periodo: ${formatoImporte.format(moneda.balance)}")
                    }
                }
            }
        }
    }
}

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
