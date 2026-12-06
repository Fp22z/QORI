package com.qori.app.navigation

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import com.qori.app.R

private data class Seccion(val pantalla: Pantalla, val nombre: String, val icono: Int)

private val secciones = listOf(
    Seccion(Pantalla.INICIO, "Inicio", R.drawable.ic_qori_nav_inicio),
    Seccion(Pantalla.CUENTAS, "Cuentas", R.drawable.ic_qori_nav_cuentas),
    Seccion(Pantalla.MOVIMIENTOS, "Movimientos", R.drawable.ic_qori_nav_movimientos),
    Seccion(Pantalla.PLANIFICAR, "Planificar", R.drawable.ic_qori_nav_planificar),
    Seccion(Pantalla.GRUPOS, "Grupos", R.drawable.ic_qori_nav_grupos)
)

@Composable
internal fun BarraNavegacion(
    pantalla: Pantalla,
    habilitada: Boolean,
    onSeleccionar: (Pantalla) -> Unit
) {
    NavigationBar {
        secciones.forEach { seccion ->
            NavigationBarItem(
                selected = pantalla == seccion.pantalla,
                enabled = habilitada,
                onClick = { onSeleccionar(seccion.pantalla) },
                icon = { Icon(painterResource(seccion.icono), contentDescription = null) },
                label = { Text(seccion.nombre) }
            )
        }
    }
}
