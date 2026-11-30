package com.qori.app.repository

import com.qori.app.data.model.AccountResponse
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class AccountsRepository {

    suspend fun obtenerCuentas(
        token: String
    ): Response<List<AccountResponse>> {

        return RetrofitClient.apiService.listAccounts(token)
    }
}
