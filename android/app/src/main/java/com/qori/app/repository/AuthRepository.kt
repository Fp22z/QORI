package com.qori.app.repository

import com.qori.app.data.model.LoginRequest
import com.qori.app.data.model.LoginResponse
import com.qori.app.data.model.UsuarioResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Response
import retrofit2.awaitResponse

class AuthRepository(
    private val apiService: ApiService = RetrofitClient.apiService
) {

    suspend fun iniciarSesion(datos: LoginRequest): Response<LoginResponse> {
        return apiService.iniciarSesion(datos).awaitResponse()
    }

    suspend fun obtenerUsuario(token: String): Response<UsuarioResponse> {
        return apiService.obtenerUsuario("Bearer $token").awaitResponse()
    }

    suspend fun cerrarSesion(token: String): Response<Map<String, String>> {
        return apiService.cerrarSesion("Bearer $token").awaitResponse()
    }
}
