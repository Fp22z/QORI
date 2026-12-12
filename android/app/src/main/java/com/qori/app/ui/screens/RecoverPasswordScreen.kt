package com.qori.app.ui.screens

import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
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
// Compone la pantalla de recuperación de contraseña con el estado disponible y conecta las acciones del usuario.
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
        Text(stringResource(R.string.ui_recuperar_contrasena), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(if (paso == 1) stringResource(R.string.ui_paso_1_de_2_te_enviaremos_un_codigo_a_tu_correo)
             else stringResource(R.string.ui_paso_2_de_2_escribe_el_codigo_y_tu_nueva_contras))
        Spacer(Modifier.height(24.dp))

        if (paso == 1) {
            OutlinedTextField(
                value = correo,
                onValueChange = { correo = it },
                label = { Text(stringResource(R.string.profile_email)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                enabled = !cargando,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            if (aviso.isNotEmpty()) {
                Text(mensajeQori(aviso), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
            }
            OutlinedTextField(
                value = codigo,
                onValueChange = { codigo = it.filter { c -> c.isDigit() }.take(10) },
                label = { Text(stringResource(R.string.ui_codigo)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                enabled = !cargando,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = nueva,
                onValueChange = { nueva = it },
                label = { Text(stringResource(R.string.ui_nueva_contrasena)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !cargando,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = confirmar,
                onValueChange = { confirmar = it },
                label = { Text(stringResource(R.string.ui_confirmar_contrasena)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !cargando,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (error.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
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
                cargando -> stringResource(R.string.ui_enviando)
                paso == 1 -> stringResource(R.string.ui_enviar_codigo)
                else -> stringResource(R.string.ui_cambiar_contrasena)
            })
        }
        if (paso == 2) {
            TextButton(onClick = { recoveryViewModel.reenviarCodigo() }, enabled = !cargando) { Text(stringResource(R.string.ui_reenviar_codigo)) }
        }
        TextButton(onClick = onBack, enabled = !cargando) { Text(stringResource(R.string.ui_volver_al_inicio_de_sesion)) }
    }
}
