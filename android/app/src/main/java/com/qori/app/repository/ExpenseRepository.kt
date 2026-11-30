package com.qori.app.repository

import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.CreateExpenseRequest
import com.qori.app.data.model.ExpenseResponse
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class ExpenseRepository {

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
            "EXPENSE"
        )
    }

    suspend fun registrarGasto(
        token: String,
        gasto: CreateExpenseRequest
    ): Response<ExpenseResponse> {
        return RetrofitClient.apiService.createExpense(
            token,
            gasto
        )
    }
}
