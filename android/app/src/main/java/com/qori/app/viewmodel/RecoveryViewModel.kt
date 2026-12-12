package com.qori.app.viewmodel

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

class RecoveryViewModel : ViewModel() {

    private val repository = RecoveryRepository()
    private var solicitudActual: Job? = null
    private var correoSolicitado = ""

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
    fun solicitarCodigo(correo: String) {
        if (paso == 1) enviarCodigo(correo)
    }

    // Reenvíar código y actualiza el estado visible con el resultado o el error.
    fun reenviarCodigo() {
        if (paso == 2) enviarCodigo(correoSolicitado)
    }

    // Envíar código y actualiza el estado visible con el resultado o el error.
    private fun enviarCodigo(correo: String) {
        if (cargando || restablecida) return

        val correoLimpio = correo.trim()
        error = when {
            correoLimpio.isEmpty() -> "Ingresa tu correo."
            !Patterns.EMAIL_ADDRESS.matcher(correoLimpio).matches() -> "Ingresa un correo válido."
            else -> ""
        }
        if (error.isNotEmpty()) return

        cargando = true
        solicitudActual = viewModelScope.launch {
            try {
                val respuesta = repository.solicitarCodigo(RecoveryRequest(correoLimpio))
                if (respuesta.isSuccessful) {
                    correoSolicitado = correoLimpio
                    aviso = respuesta.body()?.mensaje ?: ""
                    paso = 2
                } else {
                    error = when (respuesta.code()) {
                        429 -> "Se alcanzó el límite de correos. Intenta en unos minutos."
                        else -> "No se pudo enviar el código. Intenta nuevamente."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                error = "No hay conexión con el servidor."
            } catch (_: JsonParseException) {
                error = "No se pudo enviar el código. Intenta nuevamente."
            } finally {
                if (isActive) cargando = false
            }
        }
    }

    // Restablece contraseña y actualiza el estado visible con el resultado o el error.
    fun restablecerContrasena(codigo: String, nueva: String, confirmar: String) {
        if (paso != 2 || cargando || restablecida) return

        val codigoLimpio = codigo.trim()
        error = when {
            !codigoLimpio.matches(Regex("[0-9]{6,10}")) -> "Escribe el código que llegó a tu correo."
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
                val datos = ResetPasswordRequest(correoSolicitado, codigoLimpio, nueva)
                val respuesta = repository.restablecerContrasena(datos)
                if (respuesta.isSuccessful) {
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
