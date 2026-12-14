package com.qori.app.ui.screens

import com.qori.app.ui.AtajoQori
import com.qori.app.ui.TituloQori
import com.qori.app.ui.EspacioPantalla
import com.qori.app.ui.EspacioBloque
import androidx.compose.ui.res.stringResource
import com.qori.app.R

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.safeDrawingPadding

// Compone la pantalla de inicio con el estado disponible y conecta las acciones del usuario.
@Composable
fun HomeScreen(
    nombre: String,
    correo: String,
    onCerrarSesion: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenProfile: () -> Unit = {},   // HU12
    onOpenExpense: () -> Unit = {},   // HU09
    onOpenBalances: () -> Unit = {},  // HU10
    accionesHabilitadas: Boolean = true,
    indicadores: @Composable () -> Unit = {}
) {
    var mostrarMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(EspacioPantalla),
        verticalArrangement = Arrangement.spacedBy(EspacioBloque)
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("QORI", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                TituloQori(stringResource(R.string.qori_greeting, nombre), correo)
            }

            Box {
                Button(
                    onClick = { mostrarMenu = true },
                    enabled = accionesHabilitadas,
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Text(
                        text = nombre.firstOrNull()
                            ?.uppercaseChar()
                            ?.toString() ?: "U"
                    )
                }

                DropdownMenu(
                    expanded = mostrarMenu && accionesHabilitadas,
                    onDismissRequest = { mostrarMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.profile_title)) },
                        enabled = accionesHabilitadas,
                        onClick = {
                            mostrarMenu = false
                            onOpenProfile()
                        }
                    )

                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_logout)) },
                        enabled = accionesHabilitadas,
                        onClick = {
                            mostrarMenu = false
                            onCerrarSesion()
                        }
                    )
                }
            }
        }

        indicadores()
        Text(stringResource(R.string.qori_quick_actions), style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AtajoQori(stringResource(R.string.ui_cuentas), R.drawable.ic_qori_nav_cuentas,
                onOpenAccounts, Modifier.weight(1f), enabled = accionesHabilitadas)
            AtajoQori(stringResource(R.string.qori_quick_expense), R.drawable.ic_qori_nav_movimientos,
                onOpenExpense, Modifier.weight(1f), enabled = accionesHabilitadas)
            AtajoQori(stringResource(R.string.ui_mis_saldos), R.drawable.ic_qori_nav_inicio,
                onOpenBalances, Modifier.weight(1f), enabled = accionesHabilitadas)
        }
    }
}
