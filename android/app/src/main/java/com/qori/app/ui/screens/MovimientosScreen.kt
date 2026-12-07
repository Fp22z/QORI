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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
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
private val tiposHistorial = listOf(
    null to "Ingresos y gastos", "INCOME" to "Ingresos", "EXPENSE" to "Gastos", "TRANSFER" to "Transferencias"
)

@Composable
internal fun MovimientosScreen(
    token: String,
    onIngreso: () -> Unit,
    onGasto: () -> Unit,
    onTransferir: () -> Unit,
    historialViewModel: HistorialViewModel,
    onEditar: (String) -> Unit
) {
    val filtros = historialViewModel.filtros
    val cuentas = listOf(null to "Todas") + historialViewModel.cuentas.map { it.id to "${it.name} (${it.currency})" }
    val error = historialViewModel.error
    val cargando = historialViewModel.cargando
    val anulando = historialViewModel.anulando
    val aviso = historialViewModel.avisoAnulacion
    val errorAnulacion = historialViewModel.errorAnulacion
    val lista = rememberLazyListState()
    var porAnular by remember { mutableStateOf<MovimientoHistorial?>(null) }

    LaunchedEffect(aviso, errorAnulacion) {
        if (aviso != null || errorAnulacion != null) lista.scrollToItem(0)
    }
    porAnular?.let { movimiento ->
        AlertDialog(
            onDismissRequest = { porAnular = null },
            title = { Text("Anular movimiento") },
            text = {
                Text("La anulación ajustará el saldo con el importe vigente y se conservará en el historial. " +
                    "No se puede deshacer desde esta pantalla.")
            },
            confirmButton = {
                TextButton(onClick = {
                    porAnular = null
                    historialViewModel.anular(token, movimiento.id)
                }) { Text("Anular") }
            },
            dismissButton = {
                TextButton(onClick = { porAnular = null }) { Text("Cancelar") }
            }
        )
    }

    LaunchedEffect(token) {
        historialViewModel.recargar(token)
    }

    LazyColumn(
        state = lista,
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Movimientos", style = MaterialTheme.typography.headlineSmall)
                Button(onClick = onIngreso, enabled = !anulando) { Text("Registrar ingreso") }
                Button(onClick = onGasto, enabled = !anulando) { Text("Registrar gasto") }
                Button(onClick = onTransferir, enabled = !anulando) { Text("Transferir entre cuentas") }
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
                    Button(onClick = { historialViewModel.aplicarFiltros(token) }, enabled = !cargando && !anulando) {
                        Text("Aplicar filtros")
                    }
                    TextButton(enabled = !cargando && !anulando, onClick = {
                        historialViewModel.editarFiltros(FiltrosHistorial())
                        historialViewModel.aplicarFiltros(token)
                    }) { Text("Limpiar") }
                }
                TextButton(enabled = !cargando && !anulando, onClick = { historialViewModel.recargar(token) }) {
                    Text("Actualizar historial")
                }
            }
        }

        if (aviso != null) item { Text(aviso) }
        if (errorAnulacion != null) item { Text(errorAnulacion, color = MaterialTheme.colorScheme.error) }
        if (anulando) item { Text("Anulando movimiento…") }
        if (error != null) {
            item { Text(error, color = MaterialTheme.colorScheme.error) }
        }
        if (!cargando && error == null && historialViewModel.movimientos.isEmpty()) {
            item { Text("No hay movimientos para los filtros seleccionados.") }
        }
        items(historialViewModel.movimientos, key = { it.id }) { movimiento ->
            FilaMovimiento(
                movimiento,
                habilitado = !anulando && !cargando,
                onEditar = { onEditar(movimiento.id) },
                onAnular = { porAnular = movimiento }
            )
        }
        if (cargando) {
            item { CircularProgressIndicator() }
        } else if (historialViewModel.hayMas) {
            item {
                OutlinedButton(onClick = { historialViewModel.cargarMas(token) }, enabled = !anulando) {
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
private fun FilaMovimiento(
    movimiento: MovimientoHistorial,
    habilitado: Boolean,
    onEditar: () -> Unit,
    onAnular: () -> Unit
) {
    val tipo = when (movimiento.type) {
        "INCOME" -> "Ingreso"
        "EXPENSE" -> "Gasto"
        else -> "Transferencia"
    }
    val signo = when (movimiento.type) {
        "INCOME" -> "+"
        "EXPENSE" -> "−"
        else -> ""
    }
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
            val destino = movimiento.toAccount
            if (destino == null) Text("$fecha · ${movimiento.account.name}")
            else Text("$fecha · ${movimiento.account.name} → ${destino.name}")
            movimiento.category?.takeIf { it.isNotBlank() }?.let { Text(it) }
            movimiento.description?.takeIf { it.isNotBlank() }?.let { Text(it) }
            if (movimiento.esAnulado) {
                Text("Anulado", color = MaterialTheme.colorScheme.error)
            }
            if (movimiento.permiteCambios) {
                TextButton(onClick = onEditar, enabled = habilitado) { Text("Editar movimiento") }
                TextButton(onClick = onAnular, enabled = habilitado) { Text("Anular movimiento") }
            }
        }
    }
}
