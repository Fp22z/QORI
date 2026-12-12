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
            "INCOME"
        )
    }

    // Registra ingreso desde el repositorio y procesa la respuesta del servicio.
    suspend fun registrarIngreso(
        token: String,
        ingreso: CreateIncomeRequest
    ): Response<IncomeResponse> {
        return apiService.createIncome(
            token,
            ingreso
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
