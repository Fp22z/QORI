package com.qori.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import com.qori.app.ui.AccionIconoQori
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.IconoQori
import com.qori.app.ui.EstadoVacioQori
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.DeudaGrupo
import com.qori.app.data.model.RecepcionGrupo
import com.qori.app.viewmodel.GruposViewModel
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal enum class AccionGrupo { CREAR, INVITAR, GASTO, LIQUIDAR, RECIBIR }

// "HU 27 aquí empieza"
// Compone la pantalla de grupos con el estado disponible y conecta las acciones del usuario.
@Composable
internal fun GruposScreen(token: String, modelo: GruposViewModel, volverInicio: () -> Unit) {
    var accion by remember { mutableStateOf<AccionGrupo?>(null) }
    var deudaElegida by remember { mutableStateOf<DeudaGrupo?>(null) }
    var recepcionElegida by remember { mutableStateOf<RecepcionGrupo?>(null) }
    val detalle = modelo.detalle
    val idioma = LocalResources.current.configuration.locales[0]
    val formato = remember(idioma) {
        NumberFormat.getNumberInstance(idioma).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    val fecha = remember(idioma) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(idioma) }

    BackHandler {
        if (!modelo.guardando) {
            if (modelo.grupoId == null) volverInicio() else modelo.abrir(token, null)
        }
    }
    LaunchedEffect(token) { modelo.cargar(token) }
    LaunchedEffect(modelo.completado) {
        if (modelo.completado) {
            accion = null
            modelo.consumirCompletado()
        }
    }
    accion?.let {
        GrupoOperacionDialog(token, it, detalle, deudaElegida, recepcionElegida, modelo) { accion = null }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            if (modelo.grupoId != null) {
                TextButton(onClick = { modelo.abrir(token, null) }, enabled = !modelo.guardando) {
                    Text(stringResource(R.string.profile_back))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    TituloQori(detalle?.nombre ?: stringResource(R.string.ui_grupos))
                    if (detalle != null) Text(
                        stringResource(R.string.qori_group_members_count, detalle.participantes.count { it.estado == "ACTIVE" }),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AccionIconoQori("↻", stringResource(R.string.ui_actualizar),
                    onClick = { modelo.cargar(token) }, enabled = !modelo.guardando)
            }
        }
        if (modelo.cargando) item { CircularProgressIndicator() }
        modelo.errorLista?.let { id ->
            item { Text(stringResource(id), color = MaterialTheme.colorScheme.error) }
        }
        if (accion == null) modelo.errorOperacion?.let { id ->
            item { Text(stringResource(id), color = MaterialTheme.colorScheme.error) }
        }

        if (modelo.grupoId == null) {
            item {
                Button(onClick = {
                    modelo.limpiarError()
                    accion = AccionGrupo.CREAR
                }, enabled = !modelo.guardando) { Text(stringResource(R.string.group_new)) }
            }
            val grupos = modelo.grupos.orEmpty()
            if (grupos.isEmpty() && !modelo.cargando && modelo.errorLista == null) {
                item { EstadoVacioQori(stringResource(R.string.group_empty), R.drawable.ic_qori_nav_grupos) }
            }
            items(grupos, key = { it.id }) { grupo ->
                if (grupo.membresia == "INVITED") {
                    TarjetaQori {
                        CabeceraGrupo(grupo.nombre, stringResource(R.string.group_invitation))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { modelo.responder(token, grupo.id, true) }, enabled = !modelo.guardando) {
                                Text(stringResource(R.string.group_accept))
                            }
                            TextButton(onClick = { modelo.responder(token, grupo.id, false) }, enabled = !modelo.guardando) {
                                Text(stringResource(R.string.group_decline))
                            }
                        }
                    }
                } else {
                    val rol = stringResource(if (grupo.rol == "OWNER") R.string.group_owner else R.string.group_member)
                    Surface(
                        onClick = { modelo.abrir(token, grupo.id) }, enabled = !modelo.guardando,
                        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) { CabeceraGrupo(grupo.nombre, rol) }
                            Text("›", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        } else if (detalle != null) {
            val nombres = detalle.participantes.associate { it.id to it.nombre }
            val habilitado = detalle.estado == "ACTIVE" && !modelo.guardando
            item {
                if (detalle.rol == "OWNER") {
                    OutlinedButton(onClick = {
                        modelo.limpiarError()
                        accion = AccionGrupo.INVITAR
                    }, enabled = habilitado) { Text(stringResource(R.string.group_invite)) }
                }
                Button(onClick = {
                    modelo.limpiarError()
                    accion = AccionGrupo.GASTO
                }, enabled = habilitado) { Text(stringResource(R.string.group_add_expense)) }
                Text(stringResource(R.string.group_members), style = MaterialTheme.typography.titleMedium)
            }
            items(detalle.participantes, key = { "miembro-${it.id}" }) { miembro ->
                val estado = when {
                    miembro.rol == "OWNER" -> stringResource(R.string.group_owner)
                    miembro.estado == "INVITED" -> stringResource(R.string.group_invited)
                    else -> stringResource(R.string.group_member)
                }
                Text("${miembro.nombre} · $estado")
            }
            item { Text(stringResource(R.string.group_expenses), style = MaterialTheme.typography.titleMedium) }
            if (detalle.gastos.isEmpty()) item { Text(stringResource(R.string.group_no_expenses)) }
            items(detalle.gastos, key = { "gasto-${it.id}" }) { gasto ->
                TarjetaQori {
                    Text(gasto.descripcion, style = MaterialTheme.typography.titleSmall)
                    Text("${formato.format(gasto.importe)} ${gasto.moneda} · ${LocalDate.parse(gasto.fecha).format(fecha)}")
                    Text(stringResource(R.string.group_paid_by, gasto.pagador_nombre))
                    gasto.cuotas.forEach { cuota ->
                        Text("${cuota.nombre} · ${formato.format(cuota.importe)} ${gasto.moneda}")
                    }
                }
            }

            // "HU 30 aquí empieza"
            item { Text(stringResource(R.string.group_debts), style = MaterialTheme.typography.titleMedium) }
            if (detalle.deudas.isEmpty()) item { Text(stringResource(R.string.group_no_debts)) }
            items(detalle.deudas) { deuda ->
                val porPagar = deuda.deudor_id == detalle.miembro_id
                val id = if (porPagar) deuda.acreedor_id else deuda.deudor_id
                val persona = nombres[id] ?: stringResource(R.string.group_member)
                TarjetaQori {
                    Text(
                        stringResource(
                            if (porPagar) R.string.group_due_to else R.string.group_due_from,
                            persona, formato.format(deuda.importe), deuda.moneda
                        )
                    )
                    if (porPagar) TextButton(onClick = {
                        modelo.limpiarError()
                        deudaElegida = deuda
                        accion = AccionGrupo.LIQUIDAR
                    }, enabled = habilitado) { Text(stringResource(R.string.group_settle)) }
                }
            }
            if (detalle.recepciones.isNotEmpty()) {
                item { Text(stringResource(R.string.group_pending_receipts), style = MaterialTheme.typography.titleMedium) }
            }
            items(detalle.recepciones, key = { "pago-${it.id}" }) { pago ->
                TarjetaQori {
                    Text(stringResource(
                        R.string.group_due_from,
                        nombres[pago.deudor_id] ?: stringResource(R.string.group_member),
                        formato.format(pago.importe), pago.moneda,
                    ))
                    TextButton(onClick = {
                        modelo.limpiarError()
                        recepcionElegida = pago
                        accion = AccionGrupo.RECIBIR
                    }, enabled = habilitado) { Text(stringResource(R.string.group_confirm_receipt)) }
                }
            }
        }
    }
}

@Composable
private fun CabeceraGrupo(nombre: String, detalle: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconoQori(R.drawable.ic_qori_nav_grupos)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombre, style = MaterialTheme.typography.titleMedium)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
