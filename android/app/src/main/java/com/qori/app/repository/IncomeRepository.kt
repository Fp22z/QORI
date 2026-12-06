package com.qori.app.repository

import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.ConfirmacionResponse
import com.qori.app.data.model.CreateIncomeRequest
import com.qori.app.data.model.IncomeResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class IncomeRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) {

    suspend fun obtenerCuentas(
        token: String
    ): Response<List<AccountResponse>> {
        return apiService.listAccounts(token)
    }

    suspend fun obtenerCategorias(
        token: String
    ): Response<List<CategoryResponse>> {
        return apiService.listCategories(
            token,
            "INCOME"
        )
    }

    suspend fun registrarIngreso(
        token: String,
        ingreso: CreateIncomeRequest
    ): Response<IncomeResponse> {
        return apiService.createIncome(
            token,
            ingreso
        )
    }

    suspend fun verificarConfirmacion(
        token: String,
        requestId: String
    ): Response<ConfirmacionResponse> {
        return apiService.getConfirmation(token, requestId)
    }
}
