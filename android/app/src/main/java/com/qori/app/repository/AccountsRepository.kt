package com.qori.app.repository

import com.qori.app.data.model.AccountEditResponse
import com.qori.app.data.model.AccountResponse
import com.qori.app.data.model.UpdateAccountRequest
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

    suspend fun obtenerParaEditar(token: String, cuentaId: String): Response<AccountEditResponse> =
        apiService.getAccountForEdit(token, cuentaId)

    suspend fun desactivarCuenta(token: String, cuentaId: String): Response<Unit> =
        apiService.archiveAccount(token, cuentaId)

    suspend fun actualizarCuenta(
        token: String,
        cuentaId: String,
        datos: UpdateAccountRequest
    ): Response<AccountEditResponse> = apiService.updateAccount(token, cuentaId, datos)
}
