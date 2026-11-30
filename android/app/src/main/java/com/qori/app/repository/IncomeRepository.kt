package com.qori.app.repository

import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CreateIncomeRequest
import com.qori.app.data.model.IncomeResponse
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class IncomeRepository {

    suspend fun obtenerCuentas(
        token: String
    ): Response<List<AccountResponse>> {
        return RetrofitClient.apiService.listAccounts(token)
    }

    suspend fun obtenerCategorias(
        token: String
    ): Response<List<CategoryResponse>> {
        return RetrofitClient.apiService.listCategories(
            token,
            "INCOME"
        )
    }

    suspend fun registrarIngreso(
        token: String,
        ingreso: CreateIncomeRequest
    ): Response<IncomeResponse> {
        return RetrofitClient.apiService.createIncome(
            token,
            ingreso
        )
    }
}
