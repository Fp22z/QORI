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

    // Obtiene cuentas desde el repositorio y procesa la respuesta del servicio.
    suspend fun obtenerCuentas(
        token: String
    ): Response<List<AccountResponse>> {

        return apiService.listAccounts(token)
    }

    // Obtiene para editar desde el repositorio y procesa la respuesta del servicio.
    suspend fun obtenerParaEditar(token: String, cuentaId: String): Response<AccountEditResponse> =
        apiService.getAccountForEdit(token, cuentaId)

    // Desactiva cuenta desde el repositorio y procesa la respuesta del servicio.
    suspend fun desactivarCuenta(token: String, cuentaId: String): Response<Unit> =
        apiService.archiveAccount(token, cuentaId)

    // Actualiza cuenta desde el repositorio y procesa la respuesta del servicio.
    suspend fun actualizarCuenta(
        token: String,
        cuentaId: String,
        datos: UpdateAccountRequest
    ): Response<AccountEditResponse> = apiService.updateAccount(token, cuentaId, datos)
}
