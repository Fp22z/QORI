package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.LoginRequest
import com.qori.app.data.model.LoginResponse
import com.qori.app.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException

class AuthViewModel : ViewModel() {

    enum class Aviso(val mensaje: String, val breve: Boolean = false) {
        USUARIO_VERIFICADO("Usuario verificado correctamente", breve = true),
        SESION_CERRADA("Sesión cerrada correctamente", breve = true),
        ERROR_INICIO("No se pudo iniciar sesión"),
        ERROR_CONEXION_INICIO("Error de conexión"),
        ERROR_VERIFICACION("No se pudo verificar la sesión"),
        ERROR_CIERRE("No se pudo cerrar la sesión"),
        ERROR_CONEXION_CIERRE("Error de conexión al cerrar sesión")
    }

    private val repository = AuthRepository()
    private var operacionEnCurso = false

    var usuarioActual by mutableStateOf<LoginResponse?>(null)
        private set

    var aviso by mutableStateOf<Aviso?>(null)
        private set

    fun iniciarSesion(correo: String, contrasena: String) {
        if (operacionEnCurso || usuarioActual != null) return
        operacionEnCurso = true

        viewModelScope.launch {
            try {
                val respuesta = repository.iniciarSesion(LoginRequest(correo, contrasena))
                val sesion = respuesta.body()

                // El inicio y la verificación son una sola operación de sesión.
                if (respuesta.isSuccessful && sesion != null && !sesion.access_token.isNullOrBlank()) {
                    verificarUsuario(sesion)
                } else {
                    aviso = Aviso.ERROR_INICIO
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                aviso = if (e is IOException) Aviso.ERROR_CONEXION_INICIO else Aviso.ERROR_INICIO
            } finally {
                operacionEnCurso = false
            }
        }
    }

    private suspend fun verificarUsuario(sesion: LoginResponse) {
        try {
            val respuesta = repository.obtenerUsuario(sesion.access_token)
            val usuario = respuesta.body()

            if (respuesta.isSuccessful && usuario != null) {
                usuarioActual = sesion.copy(nombre = usuario.nombre, correo = usuario.correo)
                aviso = Aviso.USUARIO_VERIFICADO
            } else {
                aviso = Aviso.ERROR_VERIFICACION
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            aviso = Aviso.ERROR_VERIFICACION
        }
    }

    fun cerrarSesion() {
        val usuario = usuarioActual ?: return
        if (operacionEnCurso) return
        operacionEnCurso = true

        viewModelScope.launch {
            try {
                val respuesta = repository.cerrarSesion(usuario.access_token)
                if (respuesta.isSuccessful) {
                    usuarioActual = null
                    aviso = Aviso.SESION_CERRADA
                } else {
                    aviso = Aviso.ERROR_CIERRE
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                aviso = if (e is IOException) Aviso.ERROR_CONEXION_CIERRE else Aviso.ERROR_CIERRE
            } finally {
                operacionEnCurso = false
            }
        }
    }

    fun actualizarNombre(nombre: String) {
        usuarioActual = usuarioActual?.copy(nombre = nombre)
    }

    fun consumirAviso() {
        aviso = null
    }
}
