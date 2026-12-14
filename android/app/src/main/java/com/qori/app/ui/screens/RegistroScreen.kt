package com.qori.app.ui.screens

import androidx.compose.foundation.layout.imePadding
import com.qori.app.ui.IconoQori
import com.qori.app.ui.TituloQori
import com.qori.app.ui.TarjetaQori
import com.qori.app.ui.mensajeQori
import com.qori.app.ui.LocalMensajesQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qori.app.viewmodel.RegistroViewModel

// Compone la pantalla de registro con el estado disponible y conecta las acciones del usuario.
@Composable
fun RegistroScreen(
    onIniciarSesion: () -> Unit
) {

    val context = LocalContext.current
    val mensajes = LocalMensajesQori.current

    var nombre by remember { mutableStateOf("") }
    var correo by remember { mutableStateOf("") }
    var contrasena by remember { mutableStateOf("") }
    var confirmarContrasena by remember { mutableStateOf("") }

    val registroViewModel: RegistroViewModel = viewModel()
    val cargando = registroViewModel.cargando
    val mensaje = registroViewModel.mensaje

    LaunchedEffect(registroViewModel) {
        registroViewModel.limpiarMensaje()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        TarjetaQori(color = MaterialTheme.colorScheme.primaryContainer) {
            IconoQori(R.drawable.ic_qori_nav_inicio)
            TituloQori(stringResource(R.string.ui_crear_cuenta_en_qori),
                stringResource(R.string.ui_completa_tus_datos_para_registrarte))
        }

        OutlinedTextField(
            value = nombre,
            onValueChange = { nombre = it },
            label = { Text(stringResource(R.string.ui_nombre_completo)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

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

        OutlinedTextField(
            value = confirmarContrasena,
            onValueChange = { confirmarContrasena = it },
            label = { Text(stringResource(R.string.ui_confirmar_contrasena)) },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val errorValidacion = registroViewModel.registrar(
                    nombre,
                    correo,
                    contrasena,
                    confirmarContrasena
                )
                if (errorValidacion != null) {
                    Toast.makeText(context, mensajes[errorValidacion] ?: errorValidacion, Toast.LENGTH_LONG).show()
                }
            },
            enabled = !cargando,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (cargando) stringResource(R.string.ui_registrando)
                else stringResource(R.string.ui_registrarse)
            )
        }

        if (cargando) {
            CircularProgressIndicator()
        }

        if (mensaje.isNotEmpty()) {
            Text(
                text = mensajeQori(mensaje),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        TextButton(
            onClick = onIniciarSesion
        ) {
            Text(stringResource(R.string.ui_ya_tienes_una_cuenta_iniciar_sesion))
        }
    }
}