package com.qori.app.viewmodel

import android.net.Uri
import android.util.Patterns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.qori.app.data.model.RecoveryRequest
import com.qori.app.data.model.ResetPasswordRequest
import com.qori.app.repository.RecoveryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class RecoveryViewModel : ViewModel() {

    private val repository = RecoveryRepository()
    private var solicitudActual: Job? = null
    private var correoSolicitado = ""
    private var verificador: String? = null
    private var codigoEnlace: String? = null

    var paso by mutableIntStateOf(1)
        private set

    var cargando by mutableStateOf(false)
        private set

    var error by mutableStateOf("")
        private set

    var aviso by mutableStateOf("")
        private set

    var restablecida by mutableStateOf(false)
        private set

    // Solicita código y actualiza el estado visible con el resultado o el error.
    fun solicitarEnlace(correo: String) {
        if (paso == 1) enviarEnlace(correo)
    }

    // Reenvíar código y actualiza el estado visible con el resultado o el error.
    fun reenviarEnlace() {
        if (paso == 2) enviarEnlace(correoSolicitado)
    }

    // Envíar código y actualiza el estado visible con el resultado o el error.
    private fun enviarEnlace(correo: String) {
        if (cargando || restablecida) return

        val correoLimpio = correo.trim()
        error = when {
            correoLimpio.isEmpty() -> "Ingresa tu correo."
            !Patterns.EMAIL_ADDRESS.matcher(correoLimpio).matches() -> "Ingresa un correo válido."
            else -> ""
        }
        if (error.isNotEmpty()) return

        if (!repository.habilitado) {
            error = "La recuperación requiere configurar el servidor HTTPS."
            return
        }
        val secreto = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
        val desafio = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(secreto.toByteArray(Charsets.US_ASCII)))
        cargando = true
        solicitudActual = viewModelScope.launch {
            try {
                val respuesta = repository.solicitarEnlace(RecoveryRequest(correoLimpio, desafio))
                if (respuesta.isSuccessful) {
                    verificador = secreto
                    codigoEnlace = null
                    correoSolicitado = correoLimpio
                    aviso = respuesta.body()?.mensaje ?: ""
                    paso = 2
                } else {
                    error = when (respuesta.code()) {
                        429 -> "Se alcanzó el límite de correos. Intenta en unos minutos."
                        else -> "No se pudo enviar el enlace. Intenta nuevamente."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                error = "No hay conexión con el servidor."
            } catch (_: JsonParseException) {
                error = "No se pudo enviar el enlace. Intenta nuevamente."
            } finally {
                if (isActive) cargando = false
            }
        }
    }

    // Restablece contraseña y actualiza el estado visible con el resultado o el error.
    fun recibirEnlace(enlace: Uri) {
        if (enlace.scheme != "com.qori.app" || enlace.encodedAuthority != "recuperacion" ||
            enlace.path !in listOf(null, "", "/")
        ) return
        val recibido = enlace.getQueryParameters("code").singleOrNull()
        if (verificador == null || recibido.isNullOrBlank() ||
            !recibido.matches(Regex("[A-Za-z0-9._~-]{1,512}"))
        ) {
            error = "El enlace no es válido o venció. Solicita otro en esta app."
            return
        }
        codigoEnlace = recibido
        paso = 3
        error = ""
    }

    fun restablecerContrasena(nueva: String, confirmar: String) {
        if (paso != 3 || cargando || restablecida) return
        val codigo = codigoEnlace ?: return
        val secreto = verificador ?: return
        error = when {
            nueva.length < 8 -> "La contraseña debe tener al menos 8 caracteres."
            !nueva.any { it.isDigit() } || nueva.all { it.isLetterOrDigit() } ->
                "La contraseña necesita al menos un número y un símbolo."

            nueva != confirmar -> "Las contraseñas no coinciden."
            else -> ""
        }
        if (error.isNotEmpty()) return

        cargando = true
        solicitudActual = viewModelScope.launch {
            try {
                val datos = ResetPasswordRequest(codigo, secreto, nueva)
                val respuesta = repository.restablecerContrasena(datos)
                if (respuesta.isSuccessful) {
                    codigoEnlace = null
                    verificador = null
                    restablecida = true
                } else {
                    error = when (respuesta.code()) {
                        429 -> "Demasiados intentos. Intenta en unos minutos."
                        400 -> leerDetalle(respuesta.errorBody()?.string())
                            ?: "No se pudo cambiar la contraseña."

                        else -> "No se pudo cambiar la contraseña. Intenta nuevamente."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                error = "No hay conexión con el servidor."
            } catch (_: JsonParseException) {
                error = "No se pudo cambiar la contraseña. Intenta nuevamente."
            } finally {
                if (isActive) cargando = false
            }
        }
    }

    // Reiniciar y actualiza el estado visible con el resultado o el error.
    fun reiniciar() {
        solicitudActual?.cancel()
        solicitudActual = null
        correoSolicitado = ""
        codigoEnlace = null
        verificador = null
        paso = 1
        cargando = false
        error = ""
        aviso = ""
        restablecida = false
    }

    // FastAPI incluye el motivo del error 400 en el campo detail.
    // Lee detalle y actualiza el estado visible con el resultado o el error.
    private fun leerDetalle(cuerpo: String?): String? = try {
        JsonParser.parseString(cuerpo ?: "").asJsonObject.get("detail")?.asString
    } catch (_: Exception) {
        null
    }
}
