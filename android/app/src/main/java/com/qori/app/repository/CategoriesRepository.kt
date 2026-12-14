package com.qori.app.repository

import com.qori.app.data.model.CreateCategoryRequest
import com.qori.app.data.model.RenameCategoryRequest
import com.qori.app.data.remote.ApiService

class CategoriesRepository(private val apiService: ApiService) {

    // Obtiene categorías desde el repositorio y procesa la respuesta del servicio.
    suspend fun obtenerCategorias(token: String, tipo: String) =
        apiService.listManagedCategories(token, tipo)

    // Crea desde el repositorio y procesa la respuesta del servicio.
    suspend fun crear(token: String, nombre: String, tipo: String) =
        apiService.createCategory(token, CreateCategoryRequest(nombre, tipo))

    // Renombra desde el repositorio y procesa la respuesta del servicio.
    suspend fun renombrar(token: String, id: String, nombre: String) =
        apiService.renameCategory(token, id, RenameCategoryRequest(nombre))

    suspend fun restaurar(token: String, id: String) = apiService.restoreCategory(token, id)

    // Desactiva desde el repositorio y procesa la respuesta del servicio.
    suspend fun desactivar(token: String, id: String) = apiService.archiveCategory(token, id)
}
