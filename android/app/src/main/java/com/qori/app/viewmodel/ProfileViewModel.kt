package com.qori.app.viewmodel

import com.qori.app.data.remote.MENSAJE_SIN_CONEXION
import com.qori.app.data.remote.mensajeErrorRed

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParseException
import com.qori.app.data.model.ProfileResponse
import com.qori.app.data.model.UpdateProfileRequest
import com.qori.app.repository.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

class ProfileViewModel(
    private val repository: ProfileRepository = ProfileRepository()
) : ViewModel() {
    private var solicitudActual: Job? = null

    var nombre by mutableStateOf("")
        private set

    var idioma by mutableStateOf("es")
        private set

    var moneda by mutableStateOf("PEN")
        private set

    var cargado by mutableStateOf(false)
        private set

    var guardando by mutableStateOf(false)
        private set

    var error by mutableStateOf("")
        private set

    var exito by mutableStateOf("")
        private set

    var perfilGuardado by mutableStateOf<ProfileResponse?>(null)
        private set

    // Carga perfil y actualiza el estado visible con el resultado o el error.
    fun cargarPerfil(token: String) {
        if (cargado || solicitudActual?.isActive == true) return

        error = ""
        solicitudActual = viewModelScope.launch {
            try {
                val respuesta = repository.obtenerPerfil(token)
                val perfil = respuesta.body()
                if (respuesta.isSuccessful && perfil != null) {
                    nombre = perfil.display_name
                    idioma = perfil.preferred_language
                    moneda = perfil.preferred_currency
                    cargado = true
                } else {
                    error = mensajeErrorRed(respuesta.code(), "No se pudo cargar tu perfil.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                error = MENSAJE_SIN_CONEXION
            } catch (_: JsonParseException) {
                error = "No se pudo cargar tu perfil."
            }
        }
    }

    // Cambia nombre y actualiza el estado visible con el resultado o el error.
    fun cambiarNombre(nuevoNombre: String) {
        nombre = nuevoNombre
        exito = ""
    }

    // Cambia idioma y actualiza el estado visible con el resultado o el error.
    fun cambiarIdioma(nuevoIdioma: String) {
        idioma = nuevoIdioma
        exito = ""
    }

    // Cambia moneda y actualiza el estado visible con el resultado o el error.
    fun cambiarMoneda(nuevaMoneda: String) {
        moneda = nuevaMoneda
        exito = ""
    }

    // Guarda perfil y actualiza el estado visible con el resultado o el error.
    fun guardarPerfil(token: String) {
        if (!cargado || guardando || perfilGuardado != null) return

        val nombreLimpio = nombre.trim()
        error = when {
            nombreLimpio.length < 2 -> "El nombre debe tener al menos 2 caracteres."
            nombreLimpio.length > 80 -> "El nombre puede tener como máximo 80 caracteres."
            else -> ""
        }
        if (error.isNotEmpty()) return

        val datos = UpdateProfileRequest(nombreLimpio, idioma, moneda)
        guardando = true
        solicitudActual = viewModelScope.launch {
            try {
                val respuesta = repository.actualizarPerfil(token, datos)
                val perfil = respuesta.body()
                if (respuesta.isSuccessful && perfil != null) {
                    nombre = perfil.display_name
                    exito = "Perfil actualizado."
                    perfilGuardado = perfil
                } else {
                    error = when (respuesta.code()) {
                        422 -> "Revisa el nombre, el idioma y la moneda."
                        else -> mensajeErrorRed(respuesta.code(), "No se pudo guardar el perfil. Intenta nuevamente.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                error = MENSAJE_SIN_CONEXION
            } catch (_: JsonParseException) {
                error = "No se pudo guardar el perfil. Intenta nuevamente."
            } finally {
                if (isActive) guardando = false
            }
        }
    }

    // Consume perfil guardado y actualiza el estado visible con el resultado o el error.
    fun consumirPerfilGuardado() {
        perfilGuardado = null
    }

    // Reiniciar y actualiza el estado visible con el resultado o el error.
    fun reiniciar() {
        solicitudActual?.cancel()
        solicitudActual = null
        nombre = ""
        idioma = "es"
        moneda = "PEN"
        cargado = false
        guardando = false
        error = ""
        exito = ""
        perfilGuardado = null
    }
}
