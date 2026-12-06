package com.qori.app.repository

import com.qori.app.data.model.AccountResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class AccountsRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) {

    suspend fun obtenerCuentas(
        token: String
    ): Response<List<AccountResponse>> {

        return apiService.listAccounts(token)
    }
}
