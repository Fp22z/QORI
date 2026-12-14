package com.qori.app.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.qori.app.ui.ColoresFiltroQori
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qori.app.viewmodel.ProfileViewModel

// "HU 12 aquí empieza"
// Compone la pantalla de perfil con el estado disponible y conecta las acciones del usuario.
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun ProfileScreen(
    token: String,
    correo: String,
    onBack: () -> Unit,
    onSaved: (String, String) -> Unit,
    profileViewModel: ProfileViewModel = viewModel(),
    onCerrarSesion: (() -> Unit)? = null
) {
    val nombre = profileViewModel.nombre
    val idioma = profileViewModel.idioma
    val moneda = profileViewModel.moneda
    val cargado = profileViewModel.cargado
    val guardando = profileViewModel.guardando
    val error = profileViewModel.error
    val exito = profileViewModel.exito
    val perfilGuardado = profileViewModel.perfilGuardado

    BackHandler { if (!guardando) onBack() }

    LaunchedEffect(token) {
        profileViewModel.cargarPerfil(token)
    }

    LaunchedEffect(perfilGuardado) {
        if (perfilGuardado != null) {
            profileViewModel.consumirPerfilGuardado()
            onSaved(perfilGuardado.display_name, perfilGuardado.preferred_language)
        }
    }

    DisposableEffect(profileViewModel, token) {
        onDispose {
            profileViewModel.reiniciar()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = onBack, enabled = !guardando) { Text(stringResource(R.string.profile_back)) }
        TituloQori(stringResource(R.string.profile_title))

        if (!cargado) {
            if (error.isNotEmpty()) {
                Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { profileViewModel.cargarPerfil(token) }) { Text(stringResource(R.string.common_retry)) }
            } else {
                CircularProgressIndicator()
            }
        } else {
            TarjetaQori(color = MaterialTheme.colorScheme.primaryContainer) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary) {
                        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
                            Text(nombre.trim().take(1).uppercase().ifEmpty { "Q" }, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(nombre, style = MaterialTheme.typography.titleMedium)
                        Text(correo, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            TarjetaQori {
                Text(stringResource(R.string.qori_account_details), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = nombre,
                    onValueChange = profileViewModel::cambiarNombre,
                    label = { Text(stringResource(R.string.profile_name)) },
                    singleLine = true,
                    enabled = !guardando,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            TarjetaQori {
                Text(stringResource(R.string.qori_preferences), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.profile_language), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(idioma == "es", { profileViewModel.cambiarIdioma("es") }, { Text("Español") },
                        enabled = !guardando, colors = ColoresFiltroQori())
                    FilterChip(idioma == "en", { profileViewModel.cambiarIdioma("en") }, { Text("English") },
                        enabled = !guardando, colors = ColoresFiltroQori())
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(stringResource(R.string.profile_currency), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(moneda == "PEN", { profileViewModel.cambiarMoneda("PEN") },
                        { Text(stringResource(R.string.currency_soles)) }, enabled = !guardando, colors = ColoresFiltroQori())
                    FilterChip(moneda == "USD", { profileViewModel.cambiarMoneda("USD") },
                        { Text(stringResource(R.string.currency_dollars)) }, enabled = !guardando, colors = ColoresFiltroQori())
                }
            }

            if (error.isNotEmpty()) Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
            if (exito.isNotEmpty()) Text(mensajeQori(exito), color = MaterialTheme.colorScheme.primary)

            Button(
                onClick = { profileViewModel.guardarPerfil(token) },
                enabled = !guardando,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(if (guardando) R.string.profile_saving else R.string.profile_save)) }
        }
        if (onCerrarSesion != null) {
            OutlinedButton(
                onClick = onCerrarSesion,
                enabled = !guardando,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.home_logout)) }
        }

    }
}
