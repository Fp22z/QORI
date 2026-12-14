package com.qori.app.navigation

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import com.qori.app.R

private data class Seccion(val pantalla: Pantalla, val nombre: Int, val icono: Int)

private val secciones = listOf(
    Seccion(Pantalla.INICIO, R.string.ui_inicio, R.drawable.ic_qori_nav_inicio),
    Seccion(Pantalla.CUENTAS, R.string.ui_cuentas, R.drawable.ic_qori_nav_cuentas),
    Seccion(Pantalla.MOVIMIENTOS, R.string.ui_movimientos, R.drawable.ic_qori_nav_movimientos),
    Seccion(Pantalla.PLANIFICAR, R.string.ui_planificar, R.drawable.ic_qori_nav_planificar),
    Seccion(Pantalla.GRUPOS, R.string.ui_grupos, R.drawable.ic_qori_nav_grupos)
)

// Barra navegacion para dirigir la navegación según la sesión y el destino solicitado.
@Composable
internal fun BarraNavegacion(
    pantalla: Pantalla,
    habilitada: Boolean,
    onSeleccionar: (Pantalla) -> Unit
) {
    val tema = MaterialTheme.colorScheme
    NavigationBar(containerColor = tema.surface, tonalElevation = 0.dp) {
        secciones.forEach { seccion ->
            NavigationBarItem(
                selected = pantalla == seccion.pantalla,
                enabled = habilitada,
                onClick = { onSeleccionar(seccion.pantalla) },
                icon = { Icon(painterResource(seccion.icono), contentDescription = null) },
                label = {
                    Text(stringResource(seccion.nombre), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall, softWrap = true)
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = tema.onPrimaryContainer, selectedTextColor = tema.primary,
                    indicatorColor = tema.primaryContainer,
                    unselectedIconColor = tema.onSurfaceVariant, unselectedTextColor = tema.onSurfaceVariant
                )
            )
        }
    }
}
