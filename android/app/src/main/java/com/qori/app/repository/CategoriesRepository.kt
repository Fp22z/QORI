package com.qori.app.repository

import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class CategoriesRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) {

    suspend fun obtenerCategorias(
        token: String,
        tipo: String
    ): Response<List<CategoryResponse>> {

        return apiService.listCategories(
            token,
            tipo
        )
    }
}
