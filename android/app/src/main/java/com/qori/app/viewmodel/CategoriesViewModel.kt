package com.qori.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qori.app.data.model.CategoryResponse
import com.qori.app.repository.CategoriesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

class CategoriesViewModel(
    private val repository: CategoriesRepository = CategoriesRepository()
) : ViewModel() {
    private var cargaActual: Job? = null

    var type by mutableStateOf("INCOME")
        private set

    var categories by mutableStateOf<List<CategoryResponse>?>(null)
        private set

    var error by mutableStateOf("")
        private set

    fun cambiarTipo(token: String, nuevoTipo: String) {
        if (nuevoTipo != type) {
            type = nuevoTipo
            cargarCategorias(token)
        }
    }

    fun cargarCategorias(token: String) {
        cargaActual?.cancel()

        cargaActual = viewModelScope.launch {
            categories = null
            error = ""

            try {
                val response = repository.obtenerCategorias(token, type)

                if (response.isSuccessful && response.body() != null) {
                    categories = response.body()
                } else {
                    error = if (response.code() == 401) {
                        "Tu sesión expiró. Vuelve a iniciar sesión."
                    } else {
                        "No se pudieron cargar las categorías."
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
        cargarCategorias(token)
    }
}