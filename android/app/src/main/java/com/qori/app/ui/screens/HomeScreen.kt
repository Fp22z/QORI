package com.qori.app.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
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
            .padding(24.dp)
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "QORI",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )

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

        Spacer(modifier = Modifier.height(40.dp))

        Text(
            text = stringResource(R.string.home_welcome),
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = stringResource(R.string.home_details),
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(text = stringResource(R.string.home_name, nombre))

        Spacer(modifier = Modifier.height(8.dp))

        Text(text = stringResource(R.string.home_email, correo))
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onOpenAccounts, enabled = accionesHabilitadas) { Text(stringResource(R.string.home_accounts)) }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onOpenExpense, enabled = accionesHabilitadas) { Text(stringResource(R.string.home_expense)) }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onOpenBalances, enabled = accionesHabilitadas) { Text(stringResource(R.string.home_balances)) }
        indicadores()
    }
}