package com.qori.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.qori.app.ui.TarjetaQori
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

        val tema = MaterialTheme.colorScheme
        Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)) {
            Surface(Modifier.fillMaxWidth(), color = tema.primary, contentColor = tema.onPrimary) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(Modifier.size(40.dp), shape = CircleShape,
                            color = tema.onPrimary, contentColor = tema.primary) {
                            Box(contentAlignment = Alignment.Center) { Text("Q", style = MaterialTheme.typography.titleLarge) }
                        }
                        Column {
                            Text("QORI", style = MaterialTheme.typography.titleLarge)
                            Text(stringResource(R.string.qori_login_brand), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(stringResource(R.string.qori_login_title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.qori_login_subtitle), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Canvas(Modifier.matchParentSize()) {
                drawCircle(tema.onPrimary.copy(alpha = 0.07f), radius = size.width * 0.30f,
                    center = Offset(size.width * 1.04f, size.height * 0.87f))
                drawCircle(tema.onPrimary.copy(alpha = 0.05f), radius = size.width * 0.25f,
                    center = Offset(size.width * 1.13f, size.height * 0.44f))
            }
        }
        TarjetaQori {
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
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(disabledContainerColor = tema.primaryContainer,
                    disabledContentColor = tema.onPrimaryContainer)
            ) {
                Text(stringResource(R.string.ui_iniciar_sesion))
            }
        }
        OutlinedButton(
            onClick = onRegistrarse,
            modifier = Modifier.fillMaxWidth(),
            enabled = !autenticando
        ) { Text(stringResource(R.string.ui_aun_no_tienes_cuenta_registrate)) }
    }
}
