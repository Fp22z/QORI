package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonParser
import com.qori.app.data.model.AccountResponse
import com.qori.app.repository.AccountsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

class AccountsViewModel(
    private val repository: AccountsRepository,
    private val tieneConfirmacionPendiente: suspend (String) -> Boolean,
    alcance: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(alcance) {
    private var cargaActual: Job? = null

    var accounts by mutableStateOf<List<AccountResponse>?>(null)
        private set

    var error by mutableStateOf("")
        private set

    var desactivando by mutableStateOf(false)
        private set

    var avisoDesactivacion by mutableStateOf<String?>(null)
        private set

    var errorDesactivacion by mutableStateOf<String?>(null)
        private set

    // Carga cuentas y actualiza el estado visible con el resultado o el error.
    fun cargarCuentas(token: String) {
        if (desactivando) return
        cargaActual?.cancel()

        cargaActual = viewModelScope.launch {
            accounts = null
            error = ""

            try {
                val response = repository.obtenerCuentas(token)
                ensureActive()
                val resultado = response.body()

                if (response.isSuccessful && resultado != null) {
                    accounts = resultado
                } else {
                    error = if (response.code() == 401) {
                        "Tu sesión expiró. Vuelve a iniciar sesión."
                    } else {
                        "No se pudieron cargar las cuentas."
                    }
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                ensureActive()
                error = "No hay conexión con el servidor."
            }
        }
    }

    // Desactiva cuenta y actualiza el estado visible con el resultado o el error.
    fun desactivarCuenta(token: String, cuentaId: String) {
        if (desactivando || accounts?.none { it.id == cuentaId } != false) return

        desactivando = true
        avisoDesactivacion = null
        errorDesactivacion = null

        viewModelScope.launch {
            var recargar = false
            try {
                val pendiente = try {
                    tieneConfirmacionPendiente(cuentaId)
                } catch (e: IOException) {
                    ensureActive()
                    errorDesactivacion = "No se pudieron comprobar las confirmaciones guardadas."
                    return@launch
                }
                ensureActive()
                if (pendiente) {
                    errorDesactivacion = "Verifica la confirmación pendiente de esta cuenta antes de desactivarla."
                    return@launch
                }

                val respuesta = repository.desactivarCuenta(token, cuentaId)
                ensureActive()
                when (respuesta.code()) {
                    204 -> {
                        accounts = accounts?.filterNot { it.id == cuentaId }
                        avisoDesactivacion = "Cuenta desactivada."
                        recargar = true
                    }
                    401 -> errorDesactivacion = "Tu sesión expiró. Vuelve a iniciar sesión."
                    404 -> {
                        errorDesactivacion = "La cuenta ya no está disponible."
                        recargar = true
                    }
                    409 -> {
                        val codigo = respuesta.errorBody()?.use { cuerpo ->
                            runCatching {
                                JsonParser.parseString(cuerpo.string()).asJsonObject
                                    .getAsJsonObject("detail").get("code").asString
                            }.getOrNull()
                        }
                        errorDesactivacion = when (codigo) {
                            "CUENTA_CON_SALDO" -> "El saldo registrado de la cuenta debe ser cero."
                            "CUENTA_CON_RESERVAS" -> "La cuenta tiene reservas activas."
                            "CUENTA_CON_PENDIENTES" -> "Resuelve las operaciones pendientes antes de desactivar la cuenta."
                            else -> "La cuenta aún no se puede desactivar."
                        }
                    }
                    else -> errorDesactivacion = "No se pudo desactivar la cuenta. Intenta nuevamente."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                ensureActive()
                errorDesactivacion = "No se pudo confirmar la desactivación. Actualiza la lista o vuelve a intentarlo."
            } catch (e: Exception) {
                ensureActive()
                errorDesactivacion = "No se pudo desactivar la cuenta. Intenta nuevamente."
            } finally {
                if (isActive) {
                    desactivando = false
                    if (recargar) cargarCuentas(token)
                }
            }
        }
    }

    // Reintenta la carga de cuentas y publica el resultado o el error en pantalla.
    fun reintentar(token: String) {
        cargarCuentas(token)
    }
}
