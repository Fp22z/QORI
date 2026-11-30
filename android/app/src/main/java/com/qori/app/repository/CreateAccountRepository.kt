package com.qori.app.repository

import com.qori.app.data.model.CreateAccountRequest
import com.qori.app.data.model.CreateAccountResponse
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Call

class CreateAccountRepository {

    fun crearCuenta(
        token: String,
        cuenta: CreateAccountRequest
    ): Call<CreateAccountResponse> {

        return RetrofitClient.apiService.createAccount(
            token,
            cuenta
        )
    }
}
