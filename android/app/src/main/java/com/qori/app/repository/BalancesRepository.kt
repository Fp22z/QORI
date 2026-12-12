package com.qori.app.repository

import com.qori.app.data.model.BalancesResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class BalancesRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) {

    // Obtiene saldos desde el repositorio y procesa la respuesta del servicio.
    suspend fun obtenerSaldos(token: String): Response<BalancesResponse> {
        return apiService.listBalances(token)
    }
}
