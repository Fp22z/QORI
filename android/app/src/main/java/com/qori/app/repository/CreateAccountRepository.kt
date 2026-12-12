package com.qori.app.repository

import com.qori.app.data.model.CreateAccountRequest
import com.qori.app.data.model.CreateAccountResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Call

class CreateAccountRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) {

    // Crea cuenta desde el repositorio y procesa la respuesta del servicio.
    fun crearCuenta(
        token: String,
        cuenta: CreateAccountRequest
    ): Call<CreateAccountResponse> {

        return apiService.createAccount(
            token,
            cuenta
        )
    }
}
