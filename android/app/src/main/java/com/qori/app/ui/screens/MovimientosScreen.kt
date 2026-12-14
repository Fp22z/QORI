package com.qori.app.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.qori.app.ui.AccionIconoQori
import com.qori.app.ui.ColoresFiltroQori
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.ui.Alignment
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalResources
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.EstadoVacioQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qori.app.data.model.FiltrosHistorial
import com.qori.app.data.model.MovimientoHistorial
import com.qori.app.viewmodel.HistorialViewModel
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val formatoFecha = DateTimeFormatter.ofPattern("dd/MM/uuuu")
// "HU 19 aquí empieza"
// Compone la pantalla de movimientos con el estado disponible y conecta las acciones del usuario.
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun MovimientosScreen(
    token: String,
    onIngreso: () -> Unit,
    onGasto: () -> Unit,
    onTransferir: () -> Unit,
    historialViewModel: HistorialViewModel,
    onEditar: (String) -> Unit
) {
    val tiposHistorial = listOf(
        null to stringResource(R.string.qori_all), "INCOME" to stringResource(R.string.ui_ingresos),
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

    var mostrarFiltros by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        state = lista,
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item {
            TituloQori(stringResource(R.string.ui_movimientos), stringResource(R.string.qori_movement_subtitle))
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onIngreso, enabled = !anulando, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text("+ ${stringResource(R.string.ui_ingreso)}")
                }
                OutlinedButton(onClick = onGasto, enabled = !anulando, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text("+ ${stringResource(R.string.ui_gasto)}")
                }
                OutlinedButton(onClick = onTransferir, enabled = !anulando, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text("⇄ ${stringResource(R.string.ui_transferencia)}")
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tiposHistorial.forEach { (tipo, nombre) ->
                    FilterChip(selected = filtros.tipo == tipo, onClick = {
                        historialViewModel.editarFiltros(filtros.copy(tipo = tipo, categoriaId = null))
                    }, enabled = !cargando && !anulando, label = { Text(nombre) }, colors = ColoresFiltroQori())
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { mostrarFiltros = !mostrarFiltros }, enabled = !anulando) {
                    Text(stringResource(R.string.qori_filters))
                }
                Button(onClick = { historialViewModel.aplicarFiltros(token) }, enabled = !cargando && !anulando) {
                    Text(stringResource(R.string.ui_aplicar_filtros))
                }
            }
            historialViewModel.errorFechas?.let { Text(mensajeQori(it), color = MaterialTheme.colorScheme.error) }
        }
        if (mostrarFiltros) item {
            TarjetaQori {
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
                TextButton(enabled = !cargando && !anulando, onClick = {
                    historialViewModel.editarFiltros(FiltrosHistorial())
                    historialViewModel.aplicarFiltros(token)
                }) { Text(stringResource(R.string.ui_limpiar)) }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.qori_history), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge)
                AccionIconoQori("↻", stringResource(R.string.ui_actualizar_historial),
                    onClick = { historialViewModel.recargar(token) }, enabled = !cargando && !anulando)
            }
        }

        if (aviso != null) item { Text(mensajeQori(aviso)) }
        if (errorAnulacion != null) item { Text(mensajeQori(errorAnulacion), color = MaterialTheme.colorScheme.error) }
        if (anulando) item { Text(stringResource(R.string.ui_anulando_movimiento)) }
        if (error != null) {
            item { Text(mensajeQori(error), color = MaterialTheme.colorScheme.error) }
        }
        if (!cargando && error == null && historialViewModel.movimientos.isEmpty()) {
            item { EstadoVacioQori(stringResource(R.string.ui_no_hay_movimientos_para_los_filtros_seleccionado), R.drawable.ic_qori_nav_movimientos) }
        }
        val movimientos = historialViewModel.movimientos
        itemsIndexed(movimientos, key = { _, movimiento -> movimiento.id }) { index, movimiento ->
            if (movimientos.getOrNull(index - 1)?.occurredOn != movimiento.occurredOn) {
                Text(
                    LocalDate.parse(movimiento.occurredOn).format(formatoFecha),
                    Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
    val seleccionarFecha = rememberSelectorFecha()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(modifier = Modifier.weight(1f), onClick = {
            val inicial = fecha ?: LocalDate.now(ZoneId.of("America/Lima"))
            seleccionarFecha(inicial) { onCambiar(it) }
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
    val idioma = LocalResources.current.configuration.locales[0]
    val formatoImporte = remember(idioma) {
        NumberFormat.getNumberInstance(idioma).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    val importe = formatoImporte.format(movimiento.amount)
    val titulo = movimiento.description?.takeIf { it.isNotBlank() }
        ?: movimiento.category?.takeIf { it.isNotBlank() } ?: tipo
    val tema = MaterialTheme.colorScheme
    val colorImporte = when (movimiento.type) {
        "INCOME" -> tema.primary
        "EXPENSE" -> tema.error
        else -> tema.secondary
    }
    val flecha = when (movimiento.type) {
        "INCOME" -> "↙"
        "EXPENSE" -> "↗"
        else -> "⇄"
    }
    val fondo = when (movimiento.type) {
        "INCOME" -> tema.primaryContainer
        "EXPENSE" -> tema.errorContainer
        else -> tema.secondaryContainer
    }
    val destino = movimiento.toAccount
    val cuenta = if (destino == null) movimiento.account.name else "${movimiento.account.name} → ${destino.name}"
    var menu by remember { mutableStateOf(false) }
    TarjetaQori(relleno = PaddingValues(horizontal = 10.dp, vertical = 9.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.small, color = fondo, contentColor = colorImporte) {
                Text(flecha, Modifier.padding(horizontal = 9.dp, vertical = 6.dp).clearAndSetSemantics {},
                    style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(tipo, movimiento.category?.takeIf { it.isNotBlank() && it != titulo }, cuenta).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = tema.onSurfaceVariant)
                if (movimiento.esAnulado) Text(stringResource(R.string.ui_anulado), color = tema.error,
                    style = MaterialTheme.typography.labelSmall)
            }
            Text("$signo$importe ${movimiento.account.currency}", Modifier.widthIn(max = 100.dp),
                style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End, color = colorImporte)
            if (movimiento.permiteCambios) {
                Box {
                    AccionIconoQori("⋮", stringResource(R.string.qori_movement_actions),
                        onClick = { menu = true }, enabled = habilitado)
                    DropdownMenu(expanded = menu && habilitado, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.ui_editar_movimiento)) }, onClick = {
                            menu = false
                            onEditar()
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.ui_anular_movimiento)) }, onClick = {
                            menu = false
                            onAnular()
                        })
                    }
                }
            }
        }
    }
}
