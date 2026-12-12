package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import com.qori.app.data.model.AccountEditResponse
import com.qori.app.data.model.UpdateAccountRequest
import com.qori.app.repository.AccountsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.time.LocalDate

internal class EditAccountViewModel(
    private val repository: AccountsRepository,
    private val cuentaId: String,
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {

    val tipos = mapOf("CASH" to "Efectivo", "BANK" to "Banco", "DIGITAL_WALLET" to "Billetera digital")

    var cuenta by mutableStateOf<AccountEditResponse?>(null)
        private set
    var cargando by mutableStateOf(false)
        private set
    var guardando by mutableStateOf(false)
        private set
    var guardado by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    // Carga los datos del dominio y publica el resultado o el error de consulta en el estado de pantalla.
    fun cargar(token: String) {
        if (cargando || guardando || cuenta != null) return
        cargando = true
        error = null

        viewModelScope.launch {
            try {
                val actual = leerCuenta(repository.obtenerParaEditar(token, cuentaId))
                ensureActive()
                cuenta = actual
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                error = mensajeError(e, "consultar")
            } finally {
                if (isActive) cargando = false
            }
        }
    }

    // Guarda y actualiza el estado visible con el resultado o el error.
    fun guardar(token: String, nombre: String, tipo: String) {
        if (cargando || guardando || guardado || cuenta == null) return

        val nombreLimpio = nombre.trim()
        error = when {
            nombreLimpio.isEmpty() -> "Ingresa el nombre."
            nombreLimpio.codePointCount(0, nombreLimpio.length) > 120 -> "El nombre admite hasta 120 caracteres."
            tipo !in tipos -> "Selecciona un tipo de cuenta válido."
            else -> null
        }
        if (error != null) return

        guardando = true
        viewModelScope.launch {
            try {
                val actual = leerCuenta(repository.actualizarCuenta(token, cuentaId, UpdateAccountRequest(nombreLimpio, tipo)))
                ensureActive()
                cuenta = actual
                guardado = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                error = mensajeError(e, "actualizar")
            } finally {
                if (isActive) guardando = false
            }
        }
    }

    // Consume guardado y actualiza el estado visible con el resultado o el error.
    fun consumirGuardado() {
        guardado = false
    }

    // Lee cuenta y actualiza el estado visible con el resultado o el error.
    private fun leerCuenta(respuesta: Response<AccountEditResponse>): AccountEditResponse {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        val datos = requireNotNull(respuesta.body())
        require(datos.id == cuentaId && datos.name.isNotBlank() && datos.type in tipos)
        require(datos.currency == "PEN" || datos.currency == "USD")
        LocalDate.parse(datos.openingOn)
        return datos
    }

    // Construye el mensaje para error y actualiza el estado visible con el resultado o el error.
    private fun mensajeError(error: Exception, accion: String): String = when (error) {
        is HttpException -> when (error.code()) {
            401 -> "Tu sesión expiró. Vuelve a iniciar sesión."
            404 -> "La cuenta activa ya no está disponible."
            409 -> "Ya tienes una cuenta activa con ese nombre y moneda."
            422 -> "Revisa el nombre y el tipo de cuenta."
            else -> "No se pudo $accion la cuenta. Intenta nuevamente."
        }
        is JsonParseException, is MalformedJsonException -> "El servidor devolvió datos de cuenta inválidos."
        is IOException -> "No hay conexión con el servidor."
        else -> "No se pudo leer la respuesta de la cuenta."
    }
}
