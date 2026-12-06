package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.AccountResponse
import com.qori.app.repository.AccountsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

class AccountsViewModel(
    private val repository: AccountsRepository = AccountsRepository()
) : ViewModel() {
    private var cargaActual: Job? = null

    var accounts by mutableStateOf<List<AccountResponse>?>(null)
        private set

    var error by mutableStateOf("")
        private set

    fun cargarCuentas(token: String) {
        cargaActual?.cancel()

        cargaActual = viewModelScope.launch {
            accounts = null
            error = ""

            try {
                val response = repository.obtenerCuentas(token)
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
                error = "No hay conexión con el servidor."
            }
        }
    }

    fun reintentar(token: String) {
        cargarCuentas(token)
    }
}
