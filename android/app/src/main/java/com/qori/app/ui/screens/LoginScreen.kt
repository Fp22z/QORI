package com.qori.app.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.qori.app.ui.TituloQori
import com.qori.app.ui.IconoQori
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
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Surface(
            Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                IconoQori(R.drawable.ic_qori_nav_inicio)
                Text("QORI", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                TituloQori(stringResource(R.string.qori_login_title), stringResource(R.string.qori_login_subtitle))
            }
        }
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


        OutlinedTextField(
            value = contrasena,
            onValueChange = { contrasena = it },
            label = { Text(stringResource(R.string.ui_contrasena)) },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )


        TextButton(
            onClick = onOlvideContrasena,
            modifier = Modifier.align(Alignment.End),
            enabled = !autenticando
        ) { Text(stringResource(R.string.ui_olvidaste_tu_contrasena)) }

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



        OutlinedButton(
            onClick = onRegistrarse,
            modifier = Modifier.fillMaxWidth(),
            enabled = !autenticando
        ) { Text(stringResource(R.string.ui_aun_no_tienes_cuenta_registrate)) }
    }
}
