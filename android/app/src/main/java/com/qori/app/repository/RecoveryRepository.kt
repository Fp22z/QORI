package com.qori.app.repository

import com.qori.app.data.model.RecoveryRequest
import com.qori.app.data.model.RecoveryResponse
import com.qori.app.data.model.ResetPasswordRequest
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class RecoveryRepository {

    // Solicita código desde el repositorio y procesa la respuesta del servicio.
    suspend fun solicitarCodigo(datos: RecoveryRequest): Response<RecoveryResponse> {
        return RetrofitClient.apiService.requestRecoveryCode(datos)
    }

    // Restablece contraseña desde el repositorio y procesa la respuesta del servicio.
    suspend fun restablecerContrasena(datos: ResetPasswordRequest): Response<RecoveryResponse> {
        return RetrofitClient.apiService.resetPassword(datos)
    }
}
