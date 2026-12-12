package com.qori.app.ui.screens

import androidx.compose.ui.res.stringResource
import com.qori.app.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

// Compone la pantalla de acceso con el estado disponible y conecta las acciones del usuario.
@Composable
fun LoginScreen(
    onIniciarSesion: (String, String) -> Unit,
    onRegistrarse: () -> Unit,
    onOlvideContrasena: () -> Unit = {},
    autenticando: Boolean = false
) {
    var correo by remember { mutableStateOf("") }
    var contrasena by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Text(
            text = "QORI",
            style = MaterialTheme.typography.headlineLarge
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(text = stringResource(R.string.ui_iniciar_sesion))

        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = correo,
            onValueChange = { correo = it },
            label = { Text(stringResource(R.string.profile_email)) },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email
            ),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = contrasena,
            onValueChange = { contrasena = it },
            label = { Text(stringResource(R.string.ui_contrasena)) },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                onIniciarSesion(correo.trim(), contrasena)
            },
            enabled = !autenticando && correo.isNotBlank() &&
                    contrasena.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.ui_iniciar_sesion))
        }


        Spacer(modifier = Modifier.height(16.dp))

        TextButton(
            onClick = onRegistrarse,
            enabled = !autenticando
        ) {
            Text(stringResource(R.string.ui_aun_no_tienes_cuenta_registrate))
        }

        // HU11 - Recuperar contraseña
        TextButton(
            onClick = onOlvideContrasena,
            enabled = !autenticando
        ) {
            Text(stringResource(R.string.ui_olvidaste_tu_contrasena))
        }

    }
}
