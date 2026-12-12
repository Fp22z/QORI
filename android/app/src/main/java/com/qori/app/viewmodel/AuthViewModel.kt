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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.UUID

class AuthViewModel(
    private val repository: AuthRepository = AuthRepository(),
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {

    class Sesion(val usuario: LoginResponse, val usuarioId: UUID, val generacion: UUID, val idioma: String)

    enum class Aviso(val mensaje: String, val breve: Boolean = false) {
        USUARIO_VERIFICADO("Usuario verificado correctamente", breve = true),
        SESION_CERRADA("Sesión cerrada en este dispositivo.", breve = true),
        SESION_EXPIRADA("Tu sesión expiró. Inicia sesión nuevamente", breve = true),
        ERROR_INICIO("No se pudo iniciar sesión"),
        ERROR_CONEXION_INICIO("Error de conexión"),
        ERROR_VERIFICACION("No se pudo verificar la sesión"),
        ERROR_CIERRE("Sesión cerrada en este dispositivo. No se pudo confirmar el cierre en el servidor.")
    }

    var operacionEnCurso by mutableStateOf(false)
        private set

    var sesionActual by mutableStateOf<Sesion?>(null)
        private set

    var aviso by mutableStateOf<Aviso?>(null)
        private set

    // Inicia sesión, valida al usuario y publica el resultado en el estado de autenticación.
    fun iniciarSesion(correo: String, contrasena: String) {
        if (operacionEnCurso || sesionActual != null) return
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

    // Verifica usuario y actualiza el estado visible con el resultado o el error.
    private suspend fun verificarUsuario(sesion: LoginResponse) {
        try {
            val respuesta = repository.obtenerUsuario(sesion.access_token)
            val usuario = respuesta.body()

            if (respuesta.isSuccessful && usuario != null) {
                val idVerificado = UUID.fromString(usuario.user_id)
                val usuarioVerificado = sesion.copy(nombre = usuario.nombre, correo = usuario.correo)
                sesionActual = Sesion(usuarioVerificado, idVerificado, UUID.randomUUID(), usuario.preferred_language ?: "es")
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

    // Sesión vigente y actualiza el estado visible con el resultado o el error.
    fun sesionVigente(generacion: UUID): Boolean =
        sesionActual?.generacion == generacion

    // Expira únicamente la sesión cuya generación coincide con la respuesta no autorizada.
    fun expirarSesion(generacion: UUID) {
        // OkHttp emite el aviso desde su hilo. El estado de sesión cambia en el principal.
        viewModelScope.launch {
            if (sesionVigente(generacion)) {
                sesionActual = null
                aviso = Aviso.SESION_EXPIRADA
            }
        }
    }

    // Cierra sesión y actualiza el estado visible con el resultado o el error.
    fun cerrarSesion(generacion: UUID) {
        val sesion = sesionActual ?: return
        if (operacionEnCurso || sesion.generacion != generacion) return

        val token = sesion.usuario.access_token
        operacionEnCurso = true
        sesionActual = null
        aviso = Aviso.SESION_CERRADA

        viewModelScope.launch {
            try {
                if (!repository.cerrarSesion(token).isSuccessful) aviso = Aviso.ERROR_CIERRE
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                aviso = Aviso.ERROR_CIERRE
            } finally {
                operacionEnCurso = false
            }
        }
    }

    // Actualiza perfil y actualiza el estado visible con el resultado o el error.
    fun actualizarPerfil(generacion: UUID, nombre: String, idioma: String) {
        val sesion = sesionActual ?: return
        if (sesion.generacion == generacion) {
            sesionActual = Sesion(sesion.usuario.copy(nombre = nombre), sesion.usuarioId, generacion, idioma)
        }
    }

    // Consume aviso y actualiza el estado visible con el resultado o el error.
    fun consumirAviso() {
        aviso = null
    }
}
