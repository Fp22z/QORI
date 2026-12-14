package com.qori.app.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Modifier
import com.qori.app.ui.ProgresoQori
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.qori.app.R
import com.qori.app.data.model.PresupuestoResponse
import com.qori.app.ui.mensajeQori
import com.qori.app.viewmodel.PresupuestosViewModel
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun EjecucionPresupuesto(
    presupuesto: PresupuestoResponse,
    modelo: PresupuestosViewModel,
    token: String
) {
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

    val tema = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            error != null -> {
                Text(mensajeQori(error), color = tema.error)
                TextButton(onClick = { modelo.cargarEjecucion(token, presupuesto) }) {
                    Text(stringResource(R.string.common_retry))
                }
            }
            ejecucion == null -> CircularProgressIndicator()
            else -> {
                val moneda = ejecucion.moneda
                val porcentaje = ejecucion.porcentaje.toFloat()
                val color = when {
                    porcentaje >= 100f -> tema.error
                    porcentaje >= 80f -> tema.tertiary
                    else -> tema.primary
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.budget_execution_spent, formatoImporte.format(ejecucion.ejecutado), moneda),
                        Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(R.string.budget_execution_percent, formatoPorcentaje.format(ejecucion.porcentaje)),
                        color = color, style = MaterialTheme.typography.labelLarge)
                }
                ProgresoQori(porcentaje / 100f, color)
                val saldo = ejecucion.restante
                Text(stringResource(R.string.budget_execution_remaining, formatoImporte.format(saldo), moneda),
                    color = if (saldo.signum() < 0) tema.error else tema.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
