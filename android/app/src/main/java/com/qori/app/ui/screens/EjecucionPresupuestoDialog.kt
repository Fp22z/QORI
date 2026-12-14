package com.qori.app.ui.screens

import com.qori.app.ui.ProgresoQori
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.PresupuestoResponse
import com.qori.app.ui.mensajeQori
import com.qori.app.viewmodel.PresupuestosViewModel
import com.qori.app.viewmodel.nombreMesPresupuesto
import java.text.NumberFormat
import java.time.YearMonth
import java.util.Locale

// "HU 23 aquí empieza"
// Ejecucion presupuesto dialog y presenta la información en el componente de interfaz.
@Composable
internal fun EjecucionPresupuestoDialog(
    presupuesto: PresupuestoResponse,
    modelo: PresupuestosViewModel,
    token: String,
    onCerrar: () -> Unit
) {
    LaunchedEffect(modelo, token, presupuesto.id) {
        modelo.cargarEjecucion(token, presupuesto)
    }
    DisposableEffect(modelo, token, presupuesto.id) {
        onDispose { modelo.cerrarEjecucion() }
    }

    val idioma = LocalResources.current.configuration.locales[0]
    val localeImportes = if (idioma.language == "es") Locale.forLanguageTag("es-PE") else idioma
    val formatoImporte = remember(localeImportes) {
        NumberFormat.getNumberInstance(localeImportes).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    val formatoPorcentaje = remember(localeImportes) {
        NumberFormat.getNumberInstance(localeImportes).apply { maximumFractionDigits = 2 }
    }
    val ejecucion = modelo.ejecucion
    val error = modelo.errorEjecucion

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.budget_execution_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(nombreMesPresupuesto(YearMonth.parse(presupuesto.inicioMes.take(7)), idioma))
                when {
                    error != null -> {
                        Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { modelo.cargarEjecucion(token, presupuesto) }) {
                            Text(stringResource(R.string.common_retry))
                        }
                    }
                    ejecucion == null -> CircularProgressIndicator()
                    else -> {
                        val moneda = ejecucion.moneda
                        Text(stringResource(R.string.budget_amount_value, formatoImporte.format(ejecucion.limite), moneda))
                        Text(stringResource(R.string.budget_execution_spent, formatoImporte.format(ejecucion.ejecutado), moneda))
                        val saldo = ejecucion.restante
                        Text(
                            stringResource(R.string.budget_execution_remaining, formatoImporte.format(saldo), moneda),
                            color = if (saldo.signum() < 0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(stringResource(R.string.budget_execution_percent, formatoPorcentaje.format(ejecucion.porcentaje)))
                        val porcentaje = ejecucion.porcentaje.toFloat()
                        val color = when {
                            porcentaje >= 100f -> MaterialTheme.colorScheme.error
                            porcentaje >= 80f -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                        ProgresoQori(porcentaje / 100f, color)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCerrar) { Text(stringResource(R.string.budget_execution_close)) }
        }
    )
}
