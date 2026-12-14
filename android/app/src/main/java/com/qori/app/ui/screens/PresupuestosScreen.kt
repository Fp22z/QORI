package com.qori.app.ui.screens

import com.qori.app.ui.EstadoVacioQori
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.HorizontalDivider
import com.qori.app.ui.AtajoQori
import com.qori.app.ui.IconoQori
import com.qori.app.ui.TituloQori
import com.qori.app.ui.AccesoQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.EspacioBloque
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.PresupuestoResponse
import com.qori.app.viewmodel.PresupuestosViewModel
import com.qori.app.viewmodel.desplazarMesPresupuesto
import com.qori.app.viewmodel.nombreMesPresupuesto
import com.qori.app.viewmodel.resumenPresupuesto
import java.text.NumberFormat
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

// Presenta accesos a presupuestos, metas, agenda, alertas y reportes.
@Composable
internal fun PlanificarScreen(
    onPresupuestos: () -> Unit,
    onMetas: () -> Unit,
    onAgenda: () -> Unit,
    onAlertas: () -> Unit,
    onReportes: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(EspacioBloque)
    ) {
        TituloQori(stringResource(R.string.ui_planificar), stringResource(R.string.qori_plan_overview))
        AccesoQori(stringResource(R.string.ui_presupuestos), R.drawable.ic_qori_nav_cuentas,
            onPresupuestos, Modifier.fillMaxWidth(), stringResource(R.string.qori_plan_budget), destacado = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AtajoQori(stringResource(R.string.goals_title), R.drawable.ic_qori_nav_inicio,
                onMetas, Modifier.weight(1f), stringResource(R.string.qori_plan_goals), secundario = true)
            AtajoQori(stringResource(R.string.agenda_titulo), R.drawable.ic_qori_nav_planificar,
                onAgenda, Modifier.weight(1f), stringResource(R.string.qori_plan_agenda))
        }
        TarjetaQori(relleno = PaddingValues(0.dp)) {
            AccesoQori(stringResource(R.string.alertas_titulo), R.drawable.ic_qori_archivo,
                onAlertas, Modifier.fillMaxWidth(), stringResource(R.string.qori_plan_alerts))
            AccesoQori(stringResource(R.string.reportes_titulo), R.drawable.ic_qori_nav_movimientos,
                onReportes, Modifier.fillMaxWidth(), stringResource(R.string.qori_plan_reports))
        }
    }
}

// Compone la pantalla de presupuestos con el estado disponible y conecta las acciones del usuario.
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun PresupuestosScreen(
    token: String,
    modelo: PresupuestosViewModel,
    onBack: () -> Unit,
    onCrear: () -> Unit = {},
    onEditar: (PresupuestoResponse) -> Unit = {},
    onArchivados: () -> Unit = {},
    archivados: Boolean = false
) {
    var presupuestoConsultado by remember(archivados, token) { mutableStateOf<String?>(null) }
    var porConfirmar by remember(archivados) { mutableStateOf<PresupuestoResponse?>(null) }
    var aviso by remember(archivados) { mutableStateOf<String?>(null) }
    val presupuestos = if (archivados) modelo.presupuestosArchivados else modelo.presupuestosActivos
    val error = modelo.errorLista
    val exito = if (archivados) modelo.restaurado else modelo.desactivado
    val errorAccion = if (archivados) modelo.errorRestauracion else modelo.errorDesactivacion
    val accion = if (archivados) stringResource(R.string.ui_restaurar) else stringResource(R.string.ui_desactivar)
    val idioma = LocalResources.current.configuration.locales[0]
    val formatoImporte = remember(idioma) {
        NumberFormat.getNumberInstance(if (idioma.language == "es") Locale.forLanguageTag("es-PE") else idioma).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }

    val cerrarEjecucion = {
        presupuestoConsultado = null
        modelo.cerrarEjecucion()
    }
    DisposableEffect(modelo, token, archivados) { onDispose { modelo.cerrarEjecucion() } }
    BackHandler {
        if (!modelo.guardando) {
            if (presupuestoConsultado != null) cerrarEjecucion() else onBack()
        }
    }
    LaunchedEffect(token) { modelo.cargarSiHaceFalta(token) }
    val mensajeRestaurado = stringResource(R.string.ui_presupuesto_restaurado)
    val mensajeDesactivado = stringResource(R.string.ui_presupuesto_desactivado)
    LaunchedEffect(exito) {
        if (exito) {
            porConfirmar = null
            if (archivados) {
                aviso = mensajeRestaurado
                modelo.consumirRestaurado()
            } else {
                aviso = mensajeDesactivado
                modelo.consumirDesactivado()
            }
        }
    }

    porConfirmar?.let { presupuesto ->
        val cancelar = { if (!modelo.guardando) porConfirmar = null }
        AlertDialog(
            onDismissRequest = cancelar,
            title = { Text(stringResource(if (archivados) R.string.budget_restore_title else R.string.budget_deactivate_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (archivados) stringResource(R.string.ui_el_presupuesto_volvera_a_aparecer_entre_los_acti)
                        else stringResource(R.string.ui_el_presupuesto_dejara_de_estar_activo_sus_regist)
                    )
                    if (modelo.guardando) LinearProgressIndicator(Modifier.fillMaxWidth())
                    errorAccion?.let { Text(mensajeQori(it), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (archivados) modelo.restaurar(token, presupuesto)
                        else modelo.desactivar(token, presupuesto)
                    },
                    enabled = !modelo.guardando && !exito
                ) { Text(accion) }
            },
            dismissButton = {
                TextButton(onClick = cancelar, enabled = !modelo.guardando) { Text(stringResource(R.string.ui_cancelar)) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TextButton(onClick = onBack, enabled = !modelo.guardando) {
                Text(if (archivados) stringResource(R.string.ui_atras) else stringResource(R.string.profile_back))
            }
        }
        item {
            Text(
                if (archivados) stringResource(R.string.ui_presupuestos_archivados) else stringResource(R.string.ui_presupuestos),
                style = MaterialTheme.typography.headlineSmall
            )
        }
        if (!archivados) item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onCrear, enabled = !modelo.guardando, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) { Text(stringResource(R.string.ui_nuevo_presupuesto)) }
                OutlinedButton(
                    onClick = onArchivados, enabled = !modelo.guardando,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_qori_archivo), contentDescription = null)
                    Text(stringResource(R.string.ui_archivados), Modifier.padding(start = 6.dp))
                }
            }
        }
        aviso?.let { mensaje -> item { Text(mensajeQori(mensaje)) } }
        when {
            error != null -> item {
                Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { modelo.cargar(token) }) { Text(stringResource(R.string.common_retry)) }
            }
            presupuestos == null -> item { CircularProgressIndicator() }
            presupuestos.isEmpty() -> item {
                EstadoVacioQori(
                    stringResource(if (archivados) R.string.ui_todavia_no_tienes_presupuestos_archivados else R.string.ui_todavia_no_tienes_presupuestos),
                    R.drawable.ic_qori_nav_cuentas
                )
            }
            else -> items(presupuestos, key = { it.id }) { presupuesto ->
                val expandido = presupuesto.id == presupuestoConsultado
                val tema = MaterialTheme.colorScheme
                TarjetaQori(relleno = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconoQori(if (archivados) R.drawable.ic_qori_archivo else R.drawable.ic_qori_nav_cuentas)
                        Column(Modifier.weight(1f)) {
                            Text(presupuesto.nombreCategoria(), style = MaterialTheme.typography.titleMedium)
                            Text(nombreMesPresupuesto(YearMonth.parse(presupuesto.inicioMes.take(7)), idioma),
                                style = MaterialTheme.typography.bodySmall, color = tema.onSurfaceVariant)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(presupuesto.nombreAmbito(), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall, color = tema.onSurfaceVariant)
                        Text(stringResource(R.string.budget_amount_value, formatoImporte.format(presupuesto.limite), presupuesto.moneda),
                            style = MaterialTheme.typography.titleSmall, color = tema.primary)
                    }
                    if (archivados) Text(stringResource(R.string.ui_desactivado))
                    if (expandido) {
                        HorizontalDivider(color = tema.outlineVariant)
                        EjecucionPresupuesto(presupuesto, modelo, token)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            if (expandido) cerrarEjecucion()
                            else {
                                modelo.cargarEjecucion(token, presupuesto)
                                presupuestoConsultado = presupuesto.id
                            }
                        }, enabled = !modelo.guardando) {
                            Text(stringResource(if (expandido) R.string.budget_execution_close else R.string.budget_execution_open))
                        }
                        if (!archivados) {
                            TextButton(onClick = {
                                cerrarEjecucion()
                                onEditar(presupuesto)
                            }, enabled = !modelo.guardando) { Text(stringResource(R.string.ui_editar)) }
                        }
                        TextButton(
                            onClick = {
                                cerrarEjecucion()
                                aviso = null
                                if (archivados) modelo.limpiarErrorRestauracion()
                                else modelo.limpiarErrorDesactivacion()
                                porConfirmar = presupuesto
                            },
                            enabled = !modelo.guardando
                        ) { Text(accion) }
                    }
                }
            }
        }
    }
}

// Compone la pantalla de presupuestos con el estado disponible y conecta las acciones del usuario.
@Composable
internal fun CrearPresupuestoScreen(
    token: String,
    modelo: PresupuestosViewModel,
    onBack: () -> Unit,
    onGuardado: () -> Unit,
    presupuesto: PresupuestoResponse? = null
) {
    var general by remember { mutableStateOf(false) }
    var categoriaId by remember { mutableStateOf<String?>(null) }
    var porCuenta by remember { mutableStateOf(false) }
    var cuentaId by remember { mutableStateOf<String?>(null) }
    var importe by remember(presupuesto?.id) { mutableStateOf(presupuesto?.limite?.toPlainString().orEmpty()) }
    var monedaGeneral by remember { mutableStateOf("PEN") }
    var mes by remember { mutableStateOf(YearMonth.now(ZoneId.of("America/Lima"))) }
    val ocupado = modelo.guardando || modelo.guardado
    val categorias = modelo.categorias
    val categoria = categorias?.firstOrNull { it.id == categoriaId }
    val cuentas = modelo.cuentas
    val cuenta = if (porCuenta) cuentas?.firstOrNull { it.id == cuentaId } else null
    val moneda = presupuesto?.moneda ?: if (porCuenta) cuenta?.currency else monedaGeneral
    val idioma = LocalResources.current.configuration.locales[0]
    val mesResumen = presupuesto?.let { YearMonth.parse(it.inicioMes.take(7)) } ?: mes
    val volver = { if (!modelo.guardando && !modelo.guardado) onBack() }

    LaunchedEffect(token, presupuesto?.id) {
        if (presupuesto == null) modelo.cargarCategorias(token) else modelo.limpiarErrorFormulario()
    }
    LaunchedEffect(token, porCuenta) { if (presupuesto == null && porCuenta) modelo.cargarCuentas(token) }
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
            Text(
                if (presupuesto == null) stringResource(R.string.ui_nuevo_presupuesto) else stringResource(R.string.ui_editar_presupuesto),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                if (presupuesto == null) stringResource(R.string.presupuesto_nuevo_resumen)
                else stringResource(R.string.ui_modifica_el_importe_maximo_de_este_presupuesto)
            )
        }

        if (presupuesto != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.budget_category_value, presupuesto.nombreCategoria()))
                    Text(stringResource(R.string.budget_scope_value, presupuesto.nombreAmbito()))
                    Text(stringResource(R.string.budget_month_value, nombreMesPresupuesto(mesResumen, idioma)))
                    Text(stringResource(R.string.field_currency_value, presupuesto.moneda))
                }
            }
        } else {
            OpcionAgenda(
                stringResource(R.string.presupuesto_alcance),
                if (general) "GENERAL" else "CATEGORIA",
                listOf(
                    "GENERAL" to stringResource(R.string.ui_general),
                    "CATEGORIA" to stringResource(R.string.ui_categoria)
                ),
                !ocupado
            ) {
                general = it == "GENERAL"
                if (general) {
                    categoriaId = null
                    porCuenta = false
                    cuentaId = null
                }
            }
            if (!general) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.ui_categoria), style = MaterialTheme.typography.titleSmall)
                SelectorPresupuesto(categoria?.name ?: stringResource(R.string.ui_seleccionar_categoria), categorias.orEmpty(),
                    !ocupado, { it.name }, { categoriaId = it.id })
                when {
                    categorias == null && modelo.errorFormulario == null -> CircularProgressIndicator()
                    categorias == null -> TextButton(onClick = { modelo.cargarCategorias(token) }) { Text(stringResource(R.string.common_retry)) }
                    categorias.isEmpty() -> Text(stringResource(R.string.ui_necesitas_una_categoria_de_gasto_activa))
                }
            }

            if (!general) Column(Modifier.selectableGroup()) {
                Text(stringResource(R.string.ui_donde_se_aplicara), style = MaterialTheme.typography.titleSmall)
                listOf(stringResource(R.string.ui_todas_mis_cuentas), stringResource(R.string.ui_una_cuenta_especifica)).forEachIndexed { indice, texto ->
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
                    Text(stringResource(R.string.ui_cuenta), style = MaterialTheme.typography.titleSmall)
                    SelectorPresupuesto(
                        cuenta?.let { "${it.name} · ${it.currency}" } ?: stringResource(R.string.ui_seleccionar_cuenta),
                        cuentas.orEmpty(), !ocupado, { "${it.name} · ${it.currency}" }, { cuentaId = it.id }
                    )
                    Text(
                        stringResource(R.string.ui_la_moneda_del_presupuesto_se_establece_segun_la),
                        style = MaterialTheme.typography.bodySmall
                    )
                    when {
                        modelo.errorCuentas != null -> {
                            Text(modelo.errorCuentas.orEmpty(), color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { modelo.cargarCuentas(token) }) { Text(stringResource(R.string.common_retry)) }
                        }
                        cuentas == null -> CircularProgressIndicator()
                        cuentas.isEmpty() -> Text(stringResource(R.string.ui_necesitas_una_cuenta_activa_para_este_ambito))
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val etiquetaImporte = stringResource(R.string.ui_importe_maximo)
            Text(etiquetaImporte, style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = importe, onValueChange = { importe = it }, placeholder = { Text("0.00") },
                    singleLine = true, enabled = !ocupado, modifier = Modifier.weight(1f)
                        .semantics { contentDescription = etiquetaImporte },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                if (presupuesto == null) {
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
        }

        if (presupuesto == null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.ui_mes), style = MaterialTheme.typography.titleSmall)
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val etiquetaAnterior = stringResource(R.string.indicator_previous_month)
                        val etiquetaSiguiente = stringResource(R.string.ui_mes_siguiente)
                        val anterior = desplazarMesPresupuesto(mes, -1)
                        val siguiente = desplazarMesPresupuesto(mes, 1)
                        IconButton(
                            onClick = { mes = anterior }, enabled = !ocupado && anterior != mes,
                            modifier = Modifier.semantics { contentDescription = etiquetaAnterior }
                        ) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
                        Text(nombreMesPresupuesto(mes, idioma).replaceFirstChar { it.titlecase() })
                        IconButton(
                            onClick = { mes = siguiente }, enabled = !ocupado && siguiente != mes,
                            modifier = Modifier.semantics { contentDescription = etiquetaSiguiente }
                        ) { Text("›", style = MaterialTheme.typography.headlineSmall) }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.ui_resumen), style = MaterialTheme.typography.titleSmall)
                Text(resumenPresupuesto(
                    importe, moneda, presupuesto?.nombreCategoria() ?: categoria?.name, mesResumen,
                    if (presupuesto == null) porCuenta else presupuesto.cuentaId != null,
                    presupuesto?.cuenta ?: presupuesto?.cuentaId ?: cuenta?.name, idioma
                ))
                Text(stringResource(R.string.ui_no_se_descontara_dinero_de_tus_cuentas), style = MaterialTheme.typography.bodySmall)
            }
        }

        if (modelo.guardando) LinearProgressIndicator(Modifier.fillMaxWidth())
        modelo.errorFormulario?.let { Text(mensajeQori(it), color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = volver, enabled = !ocupado, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.ui_cancelar))
            }
            Button(
                onClick = {
                    if (presupuesto != null) {
                        modelo.editar(token, presupuesto, importe)
                    } else if (moneda != null && (!porCuenta || cuenta != null)) {
                        modelo.guardar(token, categoriaId, mes.toString(), moneda, importe, cuenta?.id, general)
                    }
                },
                enabled = !ocupado && (presupuesto != null ||
                    general || (categoriaId != null && (!porCuenta || cuenta != null))),
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.ui_guardar)) }
        }
    }
}

// Obtiene la categoría o presenta la etiqueta de presupuesto general cuando no hay categoría.
@Composable
private fun PresupuestoResponse.nombreCategoria() =
    categoria ?: if (categoriaId == null) stringResource(R.string.ui_general) else stringResource(R.string.ui_categoria)

// Presenta el ámbito del presupuesto como todas las cuentas o como la cuenta elegida.
@Composable
private fun PresupuestoResponse.nombreAmbito() =
    if (cuentaId == null) stringResource(R.string.ui_todas_mis_cuentas) else stringResource(R.string.account_name_value, cuenta ?: cuentaId)

// Muestra un menú desplegable genérico y entrega la opción seleccionada al formulario.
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
