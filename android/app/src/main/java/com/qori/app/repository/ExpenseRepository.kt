package com.qori.app.repository

import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.CategoryResponse
import com.qori.app.data.model.ConfirmacionResponse
import com.qori.app.data.model.CreateExpenseRequest
import com.qori.app.data.model.ExpenseResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

// "HU 9 aquí empieza"
class ExpenseRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) {

    // Obtiene cuentas desde el repositorio y procesa la respuesta del servicio.
    suspend fun obtenerCuentas(
        token: String
    ): Response<List<AccountResponse>> {
        return apiService.listAccounts(token)
    }

    // Obtiene categorías desde el repositorio y procesa la respuesta del servicio.
    suspend fun obtenerCategorias(
        token: String
    ): Response<List<CategoryResponse>> {
        return apiService.listCategories(
            token,
            "EXPENSE"
        )
    }

    // Registra gasto desde el repositorio y procesa la respuesta del servicio.
    suspend fun registrarGasto(
        token: String,
        gasto: CreateExpenseRequest
    ): Response<ExpenseResponse> {
        return apiService.createExpense(
            token,
            gasto
        )
    }

    // Verifica confirmación desde el repositorio y procesa la respuesta del servicio.
    suspend fun verificarConfirmacion(
        token: String,
        requestId: String
    ): Response<ConfirmacionResponse> {
        return apiService.getConfirmation(token, requestId)
    }
}
