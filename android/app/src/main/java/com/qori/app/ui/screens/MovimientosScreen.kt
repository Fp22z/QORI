package com.qori.app.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.qori.app.data.model.FiltrosHistorial
import com.qori.app.data.model.MovimientoHistorial
import com.qori.app.viewmodel.HistorialViewModel
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val formatoFecha = DateTimeFormatter.ofPattern("dd/MM/uuuu")
private val tiposHistorial = listOf(null to "Todos", "INCOME" to "Ingresos", "EXPENSE" to "Gastos")

@Composable
internal fun MovimientosScreen(
    token: String,
    onIngreso: () -> Unit,
    onGasto: () -> Unit,
    historialViewModel: HistorialViewModel,
    onEditar: (String) -> Unit
) {
    val filtros = historialViewModel.filtros
    val cuentas = listOf(null to "Todas") + historialViewModel.cuentas.map { it.id to "${it.name} (${it.currency})" }
    val error = historialViewModel.error
    val cargando = historialViewModel.cargando

    LaunchedEffect(token) {
        historialViewModel.recargar(token)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Movimientos", style = MaterialTheme.typography.headlineSmall)
                Button(onClick = onIngreso) { Text("Registrar ingreso") }
                Button(onClick = onGasto) { Text("Registrar gasto") }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FiltroLista("Tipo", filtros.tipo, tiposHistorial) {
                    historialViewModel.editarFiltros(filtros.copy(tipo = it))
                }
                FiltroLista("Cuenta", filtros.cuentaId, cuentas) {
                    historialViewModel.editarFiltros(filtros.copy(cuentaId = it))
                }
                FiltroFecha("Desde", filtros.desde) {
                    historialViewModel.editarFiltros(filtros.copy(desde = it))
                }
                FiltroFecha("Hasta", filtros.hasta) {
                    historialViewModel.editarFiltros(filtros.copy(hasta = it))
                }
                historialViewModel.errorFechas?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { historialViewModel.aplicarFiltros(token) }, enabled = !cargando) {
                        Text("Aplicar filtros")
                    }
                    TextButton(enabled = !cargando, onClick = {
                        historialViewModel.editarFiltros(FiltrosHistorial())
                        historialViewModel.aplicarFiltros(token)
                    }) { Text("Limpiar") }
                }
                TextButton(enabled = !cargando, onClick = { historialViewModel.recargar(token) }) {
                    Text("Actualizar historial")
                }
            }
        }

        if (error != null) {
            item { Text(error, color = MaterialTheme.colorScheme.error) }
        }
        if (!cargando && error == null && historialViewModel.movimientos.isEmpty()) {
            item { Text("No hay movimientos confirmados para los filtros seleccionados.") }
        }
        items(historialViewModel.movimientos, key = { it.id }) { movimiento ->
            FilaMovimiento(movimiento, onEditar = { onEditar(movimiento.id) })
        }
        if (cargando) {
            item { CircularProgressIndicator() }
        } else if (historialViewModel.hayMas) {
            item {
                OutlinedButton(onClick = { historialViewModel.cargarMas(token) }) {
                    Text(if (error == null) "Cargar más" else "Reintentar página")
                }
            }
        }
    }
}

@Composable
private fun FiltroLista(
    etiqueta: String,
    seleccion: String?,
    opciones: List<Pair<String?, String>>,
    onSeleccionar: (String?) -> Unit
) {
    var abierto by remember { mutableStateOf(false) }
    val nombre = opciones.firstOrNull { it.first == seleccion }?.second ?: "Sin selección"
    Column {
        OutlinedButton(onClick = { abierto = true }) { Text("$etiqueta: $nombre") }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEach { (id, texto) ->
                DropdownMenuItem(text = { Text(texto) }, onClick = {
                    abierto = false
                    onSeleccionar(id)
                })
            }
        }
    }
}

@Composable
private fun FiltroFecha(etiqueta: String, fecha: LocalDate?, onCambiar: (LocalDate?) -> Unit) {
    val contexto = LocalContext.current
    var selector by remember { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(Unit) {
        onDispose { selector?.dismiss() }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            val inicial = fecha ?: LocalDate.now(ZoneId.of("America/Lima"))
            selector = DatePickerDialog(
                contexto,
                { _, anio, mes, dia -> onCambiar(LocalDate.of(anio, mes + 1, dia)) },
                inicial.year, inicial.monthValue - 1, inicial.dayOfMonth
            ).also { it.show() }
        }) { Text("$etiqueta: ${fecha?.format(formatoFecha) ?: "Cualquier fecha"}") }
        if (fecha != null) {
            TextButton(onClick = { onCambiar(null) }) { Text("Quitar") }
        }
    }
}

@Composable
private fun FilaMovimiento(movimiento: MovimientoHistorial, onEditar: () -> Unit) {
    val tipo = if (movimiento.type == "INCOME") "Ingreso" else "Gasto"
    val signo = if (movimiento.type == "INCOME") "+" else "−"
    val formatoImporte = remember {
        NumberFormat.getNumberInstance(Locale.forLanguageTag("es-PE")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    val importe = formatoImporte.format(movimiento.amount)
    val fecha = LocalDate.parse(movimiento.occurredOn).format(formatoFecha)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("$tipo · $signo$importe ${movimiento.account.currency}", style = MaterialTheme.typography.titleMedium)
            Text("$fecha · ${movimiento.account.name}")
            movimiento.category?.takeIf { it.isNotBlank() }?.let { Text(it) }
            movimiento.description?.takeIf { it.isNotBlank() }?.let { Text(it) }
            TextButton(onClick = onEditar) { Text("Editar movimiento") }
        }
    }
}
