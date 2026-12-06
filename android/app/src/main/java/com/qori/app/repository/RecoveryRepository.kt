package com.qori.app.repository

import com.qori.app.data.model.RecoveryRequest
import com.qori.app.data.model.RecoveryResponse
import com.qori.app.data.model.ResetPasswordRequest
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class RecoveryRepository {

    suspend fun solicitarCodigo(datos: RecoveryRequest): Response<RecoveryResponse> {
        return RetrofitClient.apiService.requestRecoveryCode(datos)
    }

    suspend fun restablecerContrasena(datos: ResetPasswordRequest): Response<RecoveryResponse> {
        return RetrofitClient.apiService.resetPassword(datos)
    }
}
