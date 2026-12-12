package com.qori.app.repository

import com.qori.app.data.model.ProfileResponse
import com.qori.app.data.model.UpdateProfileRequest
import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response

class ProfileRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) {

    // Obtiene perfil desde el repositorio y procesa la respuesta del servicio.
    suspend fun obtenerPerfil(token: String): Response<ProfileResponse> {
        return apiService.getProfile(token)
    }

    // Actualiza perfil desde el repositorio y procesa la respuesta del servicio.
    suspend fun actualizarPerfil(
        token: String,
        datos: UpdateProfileRequest
    ): Response<ProfileResponse> {
        return apiService.updateProfile(token, datos)
    }
}
