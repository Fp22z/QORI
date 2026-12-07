package com.qori.app.repository

import com.qori.app.data.model.CreateCategoryRequest
import com.qori.app.data.model.RenameCategoryRequest
import com.qori.app.data.remote.ApiService

class CategoriesRepository(private val apiService: ApiService) {

    suspend fun obtenerCategorias(token: String, tipo: String) =
        apiService.listManagedCategories(token, tipo)

    suspend fun crear(token: String, nombre: String, tipo: String) =
        apiService.createCategory(token, CreateCategoryRequest(nombre, tipo))

    suspend fun renombrar(token: String, id: String, nombre: String) =
        apiService.renameCategory(token, id, RenameCategoryRequest(nombre))

    suspend fun desactivar(token: String, id: String) = apiService.archiveCategory(token, id)
}
