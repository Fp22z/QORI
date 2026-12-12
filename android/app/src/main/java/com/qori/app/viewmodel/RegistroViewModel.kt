package com.qori.app.viewmodel

import android.util.Patterns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.qori.app.data.model.RegistroRequest
import com.qori.app.data.model.RegistroResponse
import com.qori.app.repository.RegistroRepository
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

class RegistroViewModel : ViewModel() {

    private val repository = RegistroRepository()
    private var solicitudActual: Call<RegistroResponse>? = null

    var cargando by mutableStateOf(false)
        private set

    var mensaje by mutableStateOf("")
        private set

    // Registra y actualiza el estado visible con el resultado o el error.
    fun registrar(
        nombre: String,
        correo: String,
        contrasena: String,
        confirmarContrasena: String
    ): String? {
        if (cargando) return null

        val nombreLimpio = nombre.trim()
        val correoLimpio = correo.trim()
        val errorValidacion = when {
            nombreLimpio.isEmpty() ||
                    correoLimpio.isEmpty() ||
                    contrasena.isEmpty() ||
                    confirmarContrasena.isEmpty() ->
                "Todos los campos son obligatorios."

            !Patterns.EMAIL_ADDRESS.matcher(correoLimpio).matches() ->
                "Ingrese un correo electrónico válido."

            contrasena.length < 8 ->
                "La contraseña debe tener al menos 8 caracteres."

            contrasena != confirmarContrasena ->
                "Las contraseñas no coinciden."

            else -> null
        }

        mensaje = errorValidacion.orEmpty()
        if (errorValidacion != null) return errorValidacion

        cargando = true
        val datos = RegistroRequest(nombreLimpio, correoLimpio, contrasena)
        val solicitud = repository.registrarUsuario(datos)
        solicitudActual = solicitud

        solicitud.enqueue(object : Callback<RegistroResponse> {
            // On response y actualiza el estado visible con el resultado o el error.
            override fun onResponse(
                call: Call<RegistroResponse>,
                response: Response<RegistroResponse>
            ) {
                if (call.isCanceled) return

                mensaje = when {
                    response.isSuccessful ->
                        response.body()?.mensaje ?: "Solicitud de registro recibida."

                    response.code() == 429 ->
                        "Se alcanzó el límite de correos de confirmación. " +
                                "Inténtalo más tarde."

                    else -> "No se pudo completar el registro."
                }
                solicitudActual = null
                cargando = false
            }

            // On failure y actualiza el estado visible con el resultado o el error.
            override fun onFailure(call: Call<RegistroResponse>, t: Throwable) {
                if (call.isCanceled) return

                mensaje = "Error de conexión con el servidor."
                solicitudActual = null
                cargando = false
            }
        })

        return null
    }

    // Limpia mensaje y actualiza el estado visible con el resultado o el error.
    fun limpiarMensaje() {
        mensaje = ""
    }

    // On cleared y actualiza el estado visible con el resultado o el error.
    override fun onCleared() {
        solicitudActual?.cancel()
        super.onCleared()
    }
}
