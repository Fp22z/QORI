package com.qori.app.repository

import com.qori.app.data.model.TransferRequest
import com.qori.app.data.remote.ApiService

internal class TransferRepository(private val apiService: ApiService) {
    // Obtiene las cuentas disponibles para elegir el origen y destino de la transferencia.
    suspend fun cuentas(token: String) = apiService.listAccounts(token)

    // Envía la solicitud de transferencia y procesa la respuesta del servidor.
    suspend fun transferir(token: String, solicitud: TransferRequest) =
        apiService.createTransfer(token, solicitud)

    // Consulta el resultado de la transferencia mediante su identificador de solicitud.
    suspend fun verificar(token: String, requestId: String) =
        apiService.getTransferConfirmation(token, requestId)
}
