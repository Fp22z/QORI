package com.qori.app.repository

import com.qori.app.data.model.TransferRequest
import com.qori.app.data.remote.ApiService

internal class TransferRepository(private val apiService: ApiService) {
    suspend fun cuentas(token: String) = apiService.listAccounts(token)

    suspend fun transferir(token: String, solicitud: TransferRequest) =
        apiService.createTransfer(token, solicitud)

    suspend fun verificar(token: String, requestId: String) =
        apiService.getTransferConfirmation(token, requestId)
}
