package com.qori.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qori.app.viewmodel.RecoveryViewModel

// HU11 - Recuperar contraseña
// Paso 1: correo → Supabase envía un código. Paso 2: código + nueva contraseña.
// onListo regresa al inicio de sesión para entrar con la nueva contraseña.
@Composable
fun RecoverPasswordScreen(onBack: () -> Unit, onListo: () -> Unit) {
    val recoveryViewModel: RecoveryViewModel = viewModel()
    val paso = recoveryViewModel.paso
    val cargando = recoveryViewModel.cargando
    val error = recoveryViewModel.error
    val aviso = recoveryViewModel.aviso
    val restablecida = recoveryViewModel.restablecida

    var correo by remember { mutableStateOf("") }
    var codigo by remember { mutableStateOf("") }
    var nueva by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf("") }

    BackHandler { if (!cargando) onBack() }

    LaunchedEffect(restablecida) {
        if (restablecida) {
            codigo = ""
            nueva = ""
            confirmar = ""
            onListo()
        }
    }

    DisposableEffect(recoveryViewModel) {
        onDispose {
            recoveryViewModel.reiniciar()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Recuperar contraseña", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(if (paso == 1) "Paso 1 de 2: te enviaremos un código a tu correo."
             else "Paso 2 de 2: escribe el código y tu nueva contraseña.")
        Spacer(Modifier.height(24.dp))

        if (paso == 1) {
            OutlinedTextField(
                value = correo,
                onValueChange = { correo = it },
                label = { Text("Correo electrónico") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                enabled = !cargando,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            if (aviso.isNotEmpty()) {
                Text(aviso, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
            }
            OutlinedTextField(
                value = codigo,
                onValueChange = { codigo = it.filter { c -> c.isDigit() }.take(10) },
                label = { Text("Código") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                enabled = !cargando,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = nueva,
                onValueChange = { nueva = it },
                label = { Text("Nueva contraseña") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !cargando,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = confirmar,
                onValueChange = { confirmar = it },
                label = { Text("Confirmar contraseña") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !cargando,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (error.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                if (paso == 1) {
                    recoveryViewModel.solicitarCodigo(correo)
                } else {
                    recoveryViewModel.restablecerContrasena(codigo, nueva, confirmar)
                }
            },
            enabled = !cargando,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(when {
                cargando -> "Enviando…"
                paso == 1 -> "Enviar código"
                else -> "Cambiar contraseña"
            })
        }
        if (paso == 2) {
            TextButton(onClick = { recoveryViewModel.reenviarCodigo() }, enabled = !cargando) { Text("Reenviar código") }
        }
        TextButton(onClick = onBack, enabled = !cargando) { Text("Volver al inicio de sesión") }
    }
}
