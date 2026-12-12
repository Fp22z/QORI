package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.R
import com.qori.app.data.model.AvisoPresupuesto
import com.qori.app.repository.AlertasRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException

internal class AlertasViewModel(private val repo: AlertasRepository) : ViewModel() {
    var avisos by mutableStateOf<List<AvisoPresupuesto>>(emptyList())
        private set
    var ocupado by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set

    // Carga los datos del dominio y publica el resultado o el error de consulta en el estado de pantalla.
    fun cargar(token: String) = ejecutar { avisos = repo.listar(token) }

    // Marca leida y actualiza el estado visible con el resultado o el error.
    fun marcarLeida(token: String, aviso: String) = ejecutar {
        repo.marcarLeida(token, aviso)
        avisos = avisos.map { if (it.id == aviso) it.copy(leida = true) else it }
    }

    // Ejecuta una operación asíncrona y centraliza el manejo de errores del modelo de vista.
    private fun ejecutar(accion: suspend () -> Unit) {
        if (ocupado) return
        ocupado = true
        error = null
        viewModelScope.launch {
            try {
                accion()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: HttpException) {
                error = if (ex.code() == 401) R.string.agenda_sesion else R.string.alertas_error
            } catch (_: Exception) {
                error = R.string.alertas_error
            } finally {
                ocupado = false
            }
        }
    }
}
