package com.qori.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

internal val EspacioPantalla = 20.dp
internal val EspacioBloque = 12.dp

@Composable
internal fun TituloQori(titulo: String, detalle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(titulo, style = MaterialTheme.typography.headlineMedium)
        detalle?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun TarjetaQori(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    relleno: PaddingValues = PaddingValues(16.dp),
    contenido: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = color),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(relleno),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = contenido
        )
    }
}

@Composable
internal fun IconoQori(@DrawableRes icono: Int, secundario: Boolean = false, color: Color? = null) {
    val tema = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.small,
        color = color ?: if (secundario) tema.secondaryContainer else tema.primaryContainer,
        contentColor = if (secundario) tema.onSecondaryContainer else tema.onPrimaryContainer
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
internal fun AccesoQori(
    titulo: String,
    @DrawableRes icono: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detalle: String? = null,
    secundario: Boolean = false,
    destacado: Boolean = false,
    enabled: Boolean = true
) {
    val tema = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = if (destacado) tema.primaryContainer else tema.surface,
        border = BorderStroke(1.dp, tema.outlineVariant)
    ) {
        Row(
            Modifier.heightIn(min = 62.dp).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconoQori(icono, secundario)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                if (detalle != null) Text(
                    detalle, style = MaterialTheme.typography.bodySmall,
                    color = tema.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun EstadoVacioQori(mensaje: String, @DrawableRes icono: Int) {
    TarjetaQori(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        IconoQori(icono)
        Text(mensaje, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ProgresoQori(fraccion: Float, color: Color = MaterialTheme.colorScheme.primary) {
    LinearProgressIndicator(
        progress = { fraccion.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(8.dp),
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceVariant
    )
}

@Composable
internal fun ColoresFiltroQori() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
)

@Composable
internal fun AtajoQori(
    titulo: String,
    @DrawableRes icono: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detalle: String? = null,
    secundario: Boolean = false,
    enabled: Boolean = true
) {
    val tema = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, enabled = enabled, modifier = modifier,
        shape = MaterialTheme.shapes.large, color = tema.surface,
        border = BorderStroke(1.dp, tema.outlineVariant)
    ) {
        Column(
            Modifier.heightIn(min = 80.dp).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconoQori(icono, secundario)
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            detalle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = tema.onSurfaceVariant) }
        }
    }
}

@Composable
internal fun AccionIconoQori(simbolo: String, etiqueta: String, onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = etiqueta }
    ) {
        Text(simbolo, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
    }
}
