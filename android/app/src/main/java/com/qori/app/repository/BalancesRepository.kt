package com.qori.app.repository

import com.qori.app.data.model.BalancesResponse
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class BalancesRepository {

    suspend fun obtenerSaldos(token: String): Response<BalancesResponse> {
        return RetrofitClient.apiService.listBalances(token)
    }
}
