package com.qori.app.repository

import com.qori.app.data.model.RecoveryRequest
import com.qori.app.data.model.RecoveryResponse
import com.qori.app.data.model.ResetPasswordRequest
import com.qori.app.BuildConfig
import com.qori.app.data.remote.ApiService
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.Response

class RecoveryRepository {
    val habilitado: Boolean get() = BuildConfig.RECOVERY_API_URL.isNotEmpty()
    private val api: ApiService by lazy {
        Retrofit.Builder().baseUrl(BuildConfig.RECOVERY_API_URL)
            .client(OkHttpClient.Builder().followRedirects(false).build())
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    }


    // Solicita código desde el repositorio y procesa la respuesta del servicio.
    suspend fun solicitarEnlace(datos: RecoveryRequest): Response<RecoveryResponse> {
        return api.requestRecoveryCode(datos)
    }

    // Restablece contraseña desde el repositorio y procesa la respuesta del servicio.
    suspend fun restablecerContrasena(datos: ResetPasswordRequest): Response<RecoveryResponse> {
        return api.resetPassword(datos)
    }
}
