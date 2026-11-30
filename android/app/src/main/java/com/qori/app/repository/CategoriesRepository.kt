package com.qori.app.repository

import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class CategoriesRepository {

    suspend fun obtenerCategorias(
        token: String,
        tipo: String
    ): Response<List<CategoryResponse>> {

        return RetrofitClient.apiService.listCategories(
            token,
            tipo
        )
    }
}
