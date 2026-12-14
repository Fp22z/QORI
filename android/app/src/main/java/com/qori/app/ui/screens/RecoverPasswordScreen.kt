package com.qori.app.ui.screens

import com.qori.app.ui.IconoQori
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
import android.net.Uri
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
// Supabase envía un enlace; el código PKCE vuelve a QORI al abrirlo.
// onListo regresa al inicio de sesión para entrar con la nueva contraseña.
// Compone la pantalla de recuperación de contraseña con el estado disponible y conecta las acciones del usuario.
@Composable
fun RecoverPasswordScreen(
    onBack: () -> Unit, onListo: () -> Unit,
    enlace: Uri? = null, consumirEnlace: () -> Unit = {}
) {
    val recoveryViewModel: RecoveryViewModel = viewModel()
    val paso = recoveryViewModel.paso
    val cargando = recoveryViewModel.cargando
    val error = recoveryViewModel.error
    val aviso = recoveryViewModel.aviso
    val restablecida = recoveryViewModel.restablecida

    var correo by remember { mutableStateOf("") }
    var nueva by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf("") }

    BackHandler { if (!cargando) onBack() }

    LaunchedEffect(enlace) {
        if (enlace != null) {
            recoveryViewModel.recibirEnlace(enlace)
            consumirEnlace()
        }
    }

    LaunchedEffect(restablecida) {
        if (restablecida) {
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
        TarjetaQori(color = MaterialTheme.colorScheme.primaryContainer) {
            IconoQori(R.drawable.ic_qori_nav_inicio)
            TituloQori(stringResource(R.string.ui_recuperar_contrasena),
                stringResource(if (paso == 3) R.string.recovery_new_password else R.string.recovery_link_help))
        }
        Spacer(Modifier.height(16.dp))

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
        } else if (paso == 2) {
            Text(mensajeQori(aviso))
        } else {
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
                when (paso) {
                    1 -> recoveryViewModel.solicitarEnlace(correo)
                    2 -> recoveryViewModel.reenviarEnlace()
                    else -> recoveryViewModel.restablecerContrasena(nueva, confirmar)
                }
            },
            enabled = !cargando,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(when {
                cargando -> R.string.ui_enviando
                paso == 1 -> R.string.recovery_send_link
                paso == 2 -> R.string.recovery_resend_link
                else -> R.string.ui_cambiar_contrasena
            }))
        }
        if (paso != 1) {
            TextButton(onClick = {
                nueva = ""
                confirmar = ""
                recoveryViewModel.reiniciar()
            }, enabled = !cargando) { Text(stringResource(R.string.recovery_restart)) }
        }
        TextButton(onClick = onBack, enabled = !cargando) { Text(stringResource(R.string.ui_volver_al_inicio_de_sesion)) }
    }
}
