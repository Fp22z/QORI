package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.BalancesResponse
import com.qori.app.repository.BalancesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

class BalancesViewModel(
    private val repository: BalancesRepository = BalancesRepository()
) : ViewModel() {
    private var cargaActual: Job? = null

    var balances by mutableStateOf<BalancesResponse?>(null)
        private set

    var error by mutableStateOf("")
        private set

    // Carga saldos y actualiza el estado visible con el resultado o el error.
    fun cargarSaldos(token: String) {
        limpiarConsulta()

        cargaActual = viewModelScope.launch {
            try {
                val response = repository.obtenerSaldos(token)
                val resultado = response.body()

                if (response.isSuccessful && resultado != null) {
                    balances = resultado
                } else {
                    error = if (response.code() == 401) {
                        "Tu sesión expiró. Vuelve a iniciar sesión."
                    } else {
                        "No se pudieron cargar los saldos."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                error = "No hay conexión con el servidor."
            }
        }
    }

    // Limpia consulta y actualiza el estado visible con el resultado o el error.
    fun limpiarConsulta() {
        cargaActual?.cancel()
        cargaActual = null
        balances = null
        error = ""
    }
}
