package com.qori.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.viewmodel.PresupuestosViewModel
import com.qori.app.viewmodel.desplazarMesPresupuesto
import com.qori.app.viewmodel.nombreMesPresupuesto
import com.qori.app.viewmodel.resumenPresupuesto
import java.text.NumberFormat
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

@Composable
internal fun PlanificarScreen(onPresupuestos: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Planificar", style = MaterialTheme.typography.headlineSmall)
        Button(onClick = onPresupuestos) { Text("Presupuestos") }
    }
}

@Composable
internal fun PresupuestosScreen(
    token: String,
    modelo: PresupuestosViewModel,
    onBack: () -> Unit,
    onCrear: () -> Unit
) {
    val presupuestos = modelo.presupuestos
    val error = modelo.errorLista
    val formatoImporte = remember {
        NumberFormat.getNumberInstance(Locale.forLanguageTag("es-PE")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    BackHandler(onBack = onBack)
    LaunchedEffect(token) { modelo.cargar(token) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { TextButton(onClick = onBack) { Text("Volver") } }
        item { Text("Presupuestos", style = MaterialTheme.typography.headlineSmall) }
        item { Button(onClick = onCrear) { Text("Nuevo presupuesto") } }
        when {
            error != null -> item {
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { modelo.cargar(token) }) { Text("Reintentar") }
            }
            presupuestos == null -> item { CircularProgressIndicator() }
            presupuestos.isEmpty() -> item { Text("Todavía no tienes presupuestos.") }
            else -> items(presupuestos, key = { it.id }) { presupuesto ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            presupuesto.categoria ?: if (presupuesto.categoriaId == null) "General" else "Categoría",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(nombreMesPresupuesto(YearMonth.parse(presupuesto.inicioMes.take(7))))
                        Text(
                            if (presupuesto.cuentaId == null) "Todas mis cuentas"
                            else "Cuenta: ${presupuesto.cuenta ?: presupuesto.cuentaId}"
                        )
                        Text("Límite: ${formatoImporte.format(presupuesto.limite)} ${presupuesto.moneda}")
                        if (presupuesto.estado == "INACTIVE") Text("Inactivo")
                    }
                }
            }
        }
    }
}

@Composable
internal fun CrearPresupuestoScreen(
    token: String,
    modelo: PresupuestosViewModel,
    onBack: () -> Unit,
    onGuardado: () -> Unit
) {
    var categoriaId by remember { mutableStateOf<String?>(null) }
    var porCuenta by remember { mutableStateOf(false) }
    var cuentaId by remember { mutableStateOf<String?>(null) }
    var importe by remember { mutableStateOf("") }
    var monedaGeneral by remember { mutableStateOf("PEN") }
    var mes by remember { mutableStateOf(YearMonth.now(ZoneId.of("America/Lima"))) }
    val ocupado = modelo.guardando || modelo.guardado
    val categorias = modelo.categorias
    val categoria = categorias?.firstOrNull { it.id == categoriaId }
    val cuentas = modelo.cuentas
    val cuenta = if (porCuenta) cuentas?.firstOrNull { it.id == cuentaId } else null
    val moneda = if (porCuenta) cuenta?.currency else monedaGeneral
    val volver = { if (!modelo.guardando && !modelo.guardado) onBack() }

    LaunchedEffect(token) { modelo.cargarCategorias(token) }
    LaunchedEffect(token, porCuenta) { if (porCuenta) modelo.cargarCuentas(token) }
    LaunchedEffect(modelo.guardado) {
        if (modelo.guardado) {
            onGuardado()
            modelo.consumirGuardado()
        }
    }
    BackHandler(onBack = volver)

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Nuevo presupuesto", style = MaterialTheme.typography.headlineSmall)
            Text("Define un límite de gasto mensual para una categoría.")
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Categoría", style = MaterialTheme.typography.titleSmall)
            SelectorPresupuesto(categoria?.name ?: "Seleccionar categoría", categorias.orEmpty(),
                !ocupado, { it.name }, { categoriaId = it.id })
            when {
                categorias == null && modelo.errorFormulario == null -> CircularProgressIndicator()
                categorias == null -> TextButton(onClick = { modelo.cargarCategorias(token) }) { Text("Reintentar") }
                categorias.isEmpty() -> Text("Necesitas una categoría de gasto activa.")
            }
        }

        Column(Modifier.selectableGroup()) {
            Text("¿Dónde se aplicará?", style = MaterialTheme.typography.titleSmall)
            listOf("Todas mis cuentas", "Una cuenta específica").forEachIndexed { indice, texto ->
                val especifica = indice == 1
                val elegir = { porCuenta = especifica }
                Row(
                    Modifier.fillMaxWidth().selectable(
                        selected = porCuenta == especifica, enabled = !ocupado, role = Role.RadioButton,
                        onClick = elegir
                    ).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = porCuenta == especifica, enabled = !ocupado, onClick = null)
                    Text(texto)
                }
            }
        }

        if (porCuenta) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Cuenta", style = MaterialTheme.typography.titleSmall)
                SelectorPresupuesto(
                    cuenta?.let { "${it.name} · ${it.currency}" } ?: "Seleccionar cuenta",
                    cuentas.orEmpty(), !ocupado, { "${it.name} · ${it.currency}" }, { cuentaId = it.id }
                )
                Text(
                    "La moneda del presupuesto se establece según la cuenta elegida.",
                    style = MaterialTheme.typography.bodySmall
                )
                when {
                    modelo.errorCuentas != null -> {
                        Text(modelo.errorCuentas.orEmpty(), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { modelo.cargarCuentas(token) }) { Text("Reintentar") }
                    }
                    cuentas == null -> CircularProgressIndicator()
                    cuentas.isEmpty() -> Text("Necesitas una cuenta activa para este ámbito.")
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Importe máximo", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = importe, onValueChange = { importe = it }, placeholder = { Text("0.00") },
                    singleLine = true, enabled = !ocupado, modifier = Modifier.weight(1f)
                        .semantics { contentDescription = "Importe máximo" },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                val monedas = listOf("PEN", "USD")
                SingleChoiceSegmentedButtonRow {
                    monedas.forEachIndexed { indice, opcion ->
                        SegmentedButton(
                            selected = moneda == opcion, onClick = { monedaGeneral = opcion },
                            enabled = !ocupado && !porCuenta,
                            shape = SegmentedButtonDefaults.itemShape(indice, monedas.size),
                            icon = {}
                        ) { Text(opcion) }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Mes", style = MaterialTheme.typography.titleSmall)
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val anterior = desplazarMesPresupuesto(mes, -1)
                    val siguiente = desplazarMesPresupuesto(mes, 1)
                    IconButton(
                        onClick = { mes = anterior }, enabled = !ocupado && anterior != mes,
                        modifier = Modifier.semantics { contentDescription = "Mes anterior" }
                    ) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
                    Text(nombreMesPresupuesto(mes).replaceFirstChar { it.titlecase() })
                    IconButton(
                        onClick = { mes = siguiente }, enabled = !ocupado && siguiente != mes,
                        modifier = Modifier.semantics { contentDescription = "Mes siguiente" }
                    ) { Text("›", style = MaterialTheme.typography.headlineSmall) }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Resumen", style = MaterialTheme.typography.titleSmall)
                Text(resumenPresupuesto(importe, moneda, categoria?.name, mes, porCuenta, cuenta?.name))
                Text("No se descontará dinero de tus cuentas.", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (modelo.guardando) LinearProgressIndicator(Modifier.fillMaxWidth())
        modelo.errorFormulario?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = volver, enabled = !ocupado, modifier = Modifier.weight(1f)) {
                Text("Cancelar")
            }
            Button(
                onClick = {
                    if (moneda != null && (!porCuenta || cuenta != null)) {
                        modelo.guardar(token, categoriaId, mes.toString(), moneda, importe, cuenta?.id)
                    }
                },
                enabled = !ocupado && !categorias.isNullOrEmpty() && (!porCuenta || cuenta != null),
                modifier = Modifier.weight(1f)
            ) { Text("Guardar") }
        }
    }
}

@Composable
private fun <T> SelectorPresupuesto(
    texto: String,
    opciones: List<T>,
    habilitado: Boolean,
    etiqueta: (T) -> String,
    onSeleccionar: (T) -> Unit
) {
    var desplegado by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { desplegado = true }, enabled = habilitado && opciones.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
        ) {
            Text(texto, Modifier.weight(1f))
            Text("▾")
        }
        DropdownMenu(expanded = desplegado && habilitado, onDismissRequest = { desplegado = false }) {
            opciones.forEach { opcion ->
                DropdownMenuItem(text = { Text(etiqueta(opcion)) }, onClick = {
                    desplegado = false
                    onSeleccionar(opcion)
                })
            }
        }
    }
}
