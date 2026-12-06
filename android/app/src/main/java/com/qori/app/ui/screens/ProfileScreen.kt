package com.qori.app.ui.screens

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

// HU12 - Perfil e idioma
// Permite ver y cambiar el nombre, el idioma preferido y la moneda principal.
// El correo se muestra pero no se edita (lo administra Supabase Auth).
// onSaved devuelve el nuevo nombre para actualizar la pantalla de inicio.
@Composable
fun ProfileScreen(
    token: String,
    correo: String,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    profileViewModel: ProfileViewModel = viewModel()
) {
    val nombre = profileViewModel.nombre
    val idioma = profileViewModel.idioma
    val moneda = profileViewModel.moneda
    val cargado = profileViewModel.cargado
    val guardando = profileViewModel.guardando
    val error = profileViewModel.error
    val exito = profileViewModel.exito
    val nombreGuardado = profileViewModel.nombreGuardado

    BackHandler { if (!guardando) onBack() }

    LaunchedEffect(token) {
        profileViewModel.cargarPerfil(token)
    }

    LaunchedEffect(nombreGuardado) {
        if (nombreGuardado != null) {
            profileViewModel.consumirNombreGuardado()
            onSaved(nombreGuardado)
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
        TextButton(onClick = onBack, enabled = !guardando) { Text("Volver") }
        Text("Mi perfil", style = MaterialTheme.typography.headlineSmall)

        if (!cargado) {
            if (error.isNotEmpty()) {
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { profileViewModel.cargarPerfil(token) }) { Text("Reintentar") }
            } else {
                CircularProgressIndicator()
            }
        } else {
            OutlinedTextField(
                value = nombre,
                onValueChange = profileViewModel::cambiarNombre,
                label = { Text("Nombre") },
                singleLine = true,
                enabled = !guardando,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = correo,
                onValueChange = {},
                label = { Text("Correo electrónico") },
                singleLine = true,
                enabled = false,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Idioma", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(idioma == "es", { profileViewModel.cambiarIdioma("es") }, { Text("Español") }, enabled = !guardando)
                FilterChip(idioma == "en", { profileViewModel.cambiarIdioma("en") }, { Text("English") }, enabled = !guardando)
            }

            Text("Moneda principal", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(moneda == "PEN", { profileViewModel.cambiarMoneda("PEN") }, { Text("Soles (S/)") }, enabled = !guardando)
                FilterChip(moneda == "USD", { profileViewModel.cambiarMoneda("USD") }, { Text("Dólares (US$)") }, enabled = !guardando)
            }

            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            if (exito.isNotEmpty()) Text(exito, color = MaterialTheme.colorScheme.primary)

            Button(
                onClick = { profileViewModel.guardarPerfil(token) },
                enabled = !guardando,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (guardando) "Guardando…" else "Guardar cambios") }
        }
    }
}
