package com.qori.app.ui.screens

import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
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
// "HU 19 aquí empieza"
// Compone la pantalla de movimientos con el estado disponible y conecta las acciones del usuario.
@Composable
internal fun MovimientosScreen(
    token: String,
    onIngreso: () -> Unit,
    onGasto: () -> Unit,
    onTransferir: () -> Unit,
    historialViewModel: HistorialViewModel,
    onEditar: (String) -> Unit
) {
    val tiposHistorial = listOf(
        null to stringResource(R.string.ui_ingresos_y_gastos), "INCOME" to stringResource(R.string.ui_ingresos),
        "EXPENSE" to stringResource(R.string.ui_gastos), "TRANSFER" to stringResource(R.string.ui_transferencias)
    )
    val filtros = historialViewModel.filtros
    val cuentas = listOf(null to stringResource(R.string.ui_todas)) + historialViewModel.cuentas.map { it.id to "${it.name} (${it.currency})" }
    val etiquetaIngreso = stringResource(R.string.ui_ingreso)
    val etiquetaGasto = stringResource(R.string.ui_gasto)
    val categorias = listOf(null to stringResource(R.string.ui_todas)) + historialViewModel.categorias
        .filter { filtros.tipo == null || it.type == filtros.tipo }
        .map {
            val tipo = if (it.type == "INCOME") etiquetaIngreso else etiquetaGasto
            it.id to ("${it.name} ($tipo)")
        }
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
            title = { Text(stringResource(R.string.ui_anular_movimiento)) },
            text = {
                Text(stringResource(R.string.ui_la_anulacion_ajustara_el_saldo_con_el_importe_vi) +
                    stringResource(R.string.ui_no_se_puede_deshacer_desde_esta_pantalla))
            },
            confirmButton = {
                TextButton(onClick = {
                    porAnular = null
                    historialViewModel.anular(token, movimiento.id)
                }) { Text(stringResource(R.string.ui_anular)) }
            },
            dismissButton = {
                TextButton(onClick = { porAnular = null }) { Text(stringResource(R.string.ui_cancelar)) }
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
                Text(stringResource(R.string.ui_movimientos), style = MaterialTheme.typography.headlineSmall)
                Button(onClick = onIngreso, enabled = !anulando) { Text(stringResource(R.string.ui_registrar_ingreso)) }
                Button(onClick = onGasto, enabled = !anulando) { Text(stringResource(R.string.home_expense)) }
                Button(onClick = onTransferir, enabled = !anulando) { Text(stringResource(R.string.ui_transferir_entre_cuentas)) }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FiltroLista(stringResource(R.string.ui_tipo), filtros.tipo, tiposHistorial) {
                    historialViewModel.editarFiltros(filtros.copy(tipo = it, categoriaId = null))
                }
                FiltroLista(stringResource(R.string.ui_cuenta), filtros.cuentaId, cuentas) {
                    historialViewModel.editarFiltros(filtros.copy(cuentaId = it))
                }
                if (filtros.tipo != "TRANSFER") {
                    FiltroLista(stringResource(R.string.ui_categoria), filtros.categoriaId, categorias) {
                        historialViewModel.editarFiltros(filtros.copy(categoriaId = it))
                    }
                }
                FiltroFecha(stringResource(R.string.indicator_from), filtros.desde) {
                    historialViewModel.editarFiltros(filtros.copy(desde = it))
                }
                FiltroFecha(stringResource(R.string.indicator_to), filtros.hasta) {
                    historialViewModel.editarFiltros(filtros.copy(hasta = it))
                }
                historialViewModel.errorFechas?.let {
                    Text(mensajeQori(it), color = MaterialTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { historialViewModel.aplicarFiltros(token) }, enabled = !cargando && !anulando) {
                        Text(stringResource(R.string.ui_aplicar_filtros))
                    }
                    TextButton(enabled = !cargando && !anulando, onClick = {
                        historialViewModel.editarFiltros(FiltrosHistorial())
                        historialViewModel.aplicarFiltros(token)
                    }) { Text(stringResource(R.string.ui_limpiar)) }
                }
                TextButton(enabled = !cargando && !anulando, onClick = { historialViewModel.recargar(token) }) {
                    Text(stringResource(R.string.ui_actualizar_historial))
                }
            }
        }

        if (aviso != null) item { Text(mensajeQori(aviso)) }
        if (errorAnulacion != null) item { Text(mensajeQori(errorAnulacion), color = MaterialTheme.colorScheme.error) }
        if (anulando) item { Text(stringResource(R.string.ui_anulando_movimiento)) }
        if (error != null) {
            item { Text(mensajeQori(error), color = MaterialTheme.colorScheme.error) }
        }
        if (!cargando && error == null && historialViewModel.movimientos.isEmpty()) {
            item { Text(stringResource(R.string.ui_no_hay_movimientos_para_los_filtros_seleccionado)) }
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
                    Text(if (error == null) stringResource(R.string.ui_cargar_mas) else stringResource(R.string.ui_reintentar_pagina))
                }
            }
        }
    }
}

// Presenta los controles para filtrar la lista de movimientos.
@Composable
private fun FiltroLista(
    etiqueta: String,
    seleccion: String?,
    opciones: List<Pair<String?, String>>,
    onSeleccionar: (String?) -> Unit
) {
    var abierto by remember { mutableStateOf(false) }
    val nombre = opciones.firstOrNull { it.first == seleccion }?.second ?: stringResource(R.string.ui_sin_seleccion)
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

// Permite elegir o limpiar la fecha usada para filtrar los movimientos.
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
        }) { Text("$etiqueta: ${fecha?.format(formatoFecha) ?: stringResource(R.string.ui_cualquier_fecha)}") }
        if (fecha != null) {
            TextButton(onClick = { onCambiar(null) }) { Text(stringResource(R.string.ui_quitar)) }
        }
    }
}

// Presenta los datos de un movimiento y sus acciones disponibles.
@Composable
private fun FilaMovimiento(
    movimiento: MovimientoHistorial,
    habilitado: Boolean,
    onEditar: () -> Unit,
    onAnular: () -> Unit
) {
    val tipo = when (movimiento.type) {
        "INCOME" -> stringResource(R.string.ui_ingreso)
        "EXPENSE" -> stringResource(R.string.ui_gasto)
        else -> stringResource(R.string.ui_transferencia)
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
                Text(stringResource(R.string.ui_anulado), color = MaterialTheme.colorScheme.error)
            }
            if (movimiento.permiteCambios) {
                TextButton(onClick = onEditar, enabled = habilitado) { Text(stringResource(R.string.ui_editar_movimiento)) }
                TextButton(onClick = onAnular, enabled = habilitado) { Text(stringResource(R.string.ui_anular_movimiento)) }
            }
        }
    }
}
