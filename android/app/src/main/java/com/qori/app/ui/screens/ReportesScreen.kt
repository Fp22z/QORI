package com.qori.app.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.ProgresoQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.EspacioBloque
import com.qori.app.ui.EstadoVacioQori
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.FilaReporte
import com.qori.app.viewmodel.ReportesViewModel
import com.qori.app.viewmodel.TipoReporte
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

// Compone la pantalla de reportes con el estado disponible y conecta las acciones del usuario.
@Composable
internal fun ReportesScreen(token: String, modelo: ReportesViewModel, volver: () -> Unit) {
    val hoy = LocalDate.now(ZoneId.of("America/Lima"))
    var tipo by rememberSaveable { mutableStateOf(TipoReporte.MOVIMIENTOS) }
    var desde by rememberSaveable { mutableStateOf(hoy.withDayOfMonth(1).toString()) }
    var hasta by rememberSaveable { mutableStateOf(hoy.toString()) }
    var moneda by rememberSaveable { mutableStateOf("PEN") }
    var grupo by rememberSaveable { mutableStateOf<String?>(null) }
    val recursos = LocalResources.current
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var contenidoCsv by rememberSaveable { mutableStateOf<String?>(null) }
    val guardarCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val contenido = contenidoCsv
        contenidoCsv = null
        if (uri != null && contenido != null) alcance.launch {
            val guardado = withContext(Dispatchers.IO) {
                runCatching {
                    val salida = checkNotNull(contexto.contentResolver.openOutputStream(uri))
                    salida.bufferedWriter(Charsets.UTF_8).use { it.write("\uFEFF"); it.write(contenido) }
                }.isSuccess
            }
            val mensaje = if (guardado) R.string.reportes_exportado else R.string.reportes_error_exportar
            Toast.makeText(contexto, recursos.getString(mensaje), Toast.LENGTH_SHORT).show()
        }
    }
    BackHandler(onBack = volver)
    LaunchedEffect(token, tipo) {
        if (tipo == TipoReporte.GRUPO) modelo.cargarGrupos(token)
    }

    LazyColumn(
        Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(EspacioBloque)
    ) {
        item {
            TextButton(onClick = volver) { Text(stringResource(R.string.agenda_volver)) }
            TituloQori(stringResource(R.string.reportes_titulo))
            TarjetaQori {
                OpcionAgenda(
                    stringResource(R.string.reportes_titulo), tipo.ruta,
                    TipoReporte.entries.map { it.ruta to stringResource(it.etiqueta) }, !modelo.ocupado
                ) { ruta -> tipo = TipoReporte.entries.first { it.ruta == ruta } }
                OpcionAgenda(
                    stringResource(R.string.reportes_moneda), moneda, listOf("PEN" to "PEN", "USD" to "USD"), !modelo.ocupado
                ) { moneda = it }
                if (tipo == TipoReporte.GRUPO) {
                    OpcionAgenda(
                        stringResource(R.string.reportes_grupo), grupo, modelo.grupos.map { it.id to it.nombre }, !modelo.ocupado
                    ) { grupo = it }
                    if (modelo.grupos.isEmpty() && !modelo.ocupado) Text(stringResource(R.string.reportes_sin_grupos))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = desde, onValueChange = { desde = it }, modifier = Modifier.weight(1f),
                        singleLine = true, label = { Text(stringResource(R.string.reportes_desde)) }
                    )
                    OutlinedTextField(
                        value = hasta, onValueChange = { hasta = it }, modifier = Modifier.weight(1f),
                        singleLine = true, label = { Text(stringResource(R.string.reportes_hasta)) }
                    )
                }
                Button(
                    onClick = { modelo.consultar(token, tipo, desde, hasta, moneda, grupo.takeIf { tipo == TipoReporte.GRUPO }) },
                    enabled = !modelo.ocupado
                ) { Text(stringResource(R.string.reportes_consultar)) }
                if (modelo.ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
                modelo.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        }
        modelo.resultado?.let { reporte ->
            item {
                Text(stringResource(reporte.tipo.etiqueta), style = MaterialTheme.typography.titleMedium)
                Text("${reporte.desde} – ${reporte.hasta} · ${reporte.moneda}")
                if (reporte.filas.isEmpty()) EstadoVacioQori(stringResource(R.string.reportes_sin_datos), R.drawable.ic_qori_nav_movimientos)
                // "HU 40 aquí empieza"
                TextButton(onClick = {
                    val titulos = listOf(
                        R.string.reportes_desde, R.string.reportes_hasta, R.string.reportes_fecha, R.string.agenda_tipo,
                        R.string.reportes_moneda, R.string.reportes_nombre, R.string.agenda_cuenta, R.string.reportes_grupo,
                        R.string.reportes_pagador, R.string.reportes_participante, R.string.agenda_importe,
                        R.string.reportes_limite, R.string.reportes_restante, R.string.reportes_porcentaje
                    ).map(recursos::getString)
                    contenidoCsv = reporteCsv(reporte, titulos) { recursos.getString(etiquetaReporte(it)) }
                    guardarCsv.launch("QORI-${reporte.tipo.ruta}-${reporte.desde}.csv")
                }, enabled = reporte.filas.isNotEmpty() && !modelo.ocupado) {
                    Text(stringResource(R.string.reportes_exportar))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.reportes_nombre), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(R.string.agenda_importe), style = MaterialTheme.typography.labelLarge)
                }
            }
            // El total más grande sirve de escala común para comparar ingreso, gasto y balance.
            val escala = reporte.filas.take(3).maxOfOrNull { it.importe.abs() }
            items(reporte.filas) { fila ->
                val barra = if (reporte.tipo == TipoReporte.MOVIMIENTOS && escala != null && escala.signum() > 0 &&
                    fila.tipo in listOf("INCOME", "EXPENSE", "BALANCE")
                ) {
                    (fila.importe.abs().toDouble() / escala.toDouble()).toFloat()
                } else null
                FilaVisible(fila, barra)
            }
        }
    }
}

// Dibuja una fila del reporte y su barra proporcional cuando existe.
@Composable
private fun FilaVisible(fila: FilaReporte, barra: Float?) {
    val etiqueta = stringResource(etiquetaReporte(fila.tipo))
    TarjetaQori {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(fila.nombre ?: etiqueta, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text("${fila.moneda} ${fila.importe.toPlainString()}")
        }
        if (barra != null) {
            ProgresoQori(barra, if (fila.tipo == "EXPENSE") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary)
        }
        if (fila.nombre != null) Text(etiqueta, style = MaterialTheme.typography.labelMedium)
        fila.fecha?.let { Text(it) }
        fila.detalle?.let { Text(it) }
        fila.grupo?.let { Text(it) }
        fila.pagador?.let { Text(stringResource(R.string.reportes_persona, stringResource(R.string.reportes_pagador), it)) }
        fila.participante?.let {
            Text(stringResource(R.string.reportes_persona, stringResource(R.string.reportes_participante), it))
        }
        fila.limite?.let {
            val rotulo = if (fila.tipo == "GOAL") R.string.reportes_objetivo else R.string.reportes_limite
            Text(stringResource(R.string.reportes_valor, stringResource(rotulo), fila.moneda, it.toPlainString()))
        }
        fila.restante?.let {
            Text(stringResource(R.string.reportes_valor, stringResource(R.string.reportes_restante), fila.moneda, it.toPlainString()))
        }
        // "HU 36 aquí empieza"
        fila.porcentaje?.let {
            Text(stringResource(R.string.reportes_valor_porcentaje, it.toPlainString()))
            ProgresoQori(it.toFloat() / 100f)
        }
    }
}

// Selecciona la etiqueta de interfaz correspondiente al tipo de reporte.
private fun etiquetaReporte(tipo: String): Int = when (tipo) {
    "INCOME", "INCOME_CATEGORY" -> R.string.agenda_ingreso
    "EXPENSE", "EXPENSE_CATEGORY" -> R.string.agenda_gasto
    "BALANCE" -> R.string.reportes_balance
    "BUDGET" -> R.string.reportes_presupuesto
    "GOAL" -> R.string.goals_title
    "SHARE" -> R.string.reportes_cuota
    "SETTLEMENT" -> R.string.reportes_liquidacion
    else -> R.string.reportes_titulo
}
