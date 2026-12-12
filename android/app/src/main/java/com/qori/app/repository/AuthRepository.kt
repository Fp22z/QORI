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

    // Autentica al usuario y devuelve la respuesta de inicio de sesión.
    suspend fun iniciarSesion(datos: LoginRequest): Response<LoginResponse> {
        return apiService.iniciarSesion(datos).awaitResponse()
    }

    // Obtiene usuario desde el repositorio y procesa la respuesta del servicio.
    suspend fun obtenerUsuario(token: String): Response<UsuarioResponse> {
        return apiService.obtenerUsuario("Bearer $token").awaitResponse()
    }

    // Cierra sesión desde el repositorio y procesa la respuesta del servicio.
    suspend fun cerrarSesion(token: String): Response<Map<String, String>> {
        return apiService.cerrarSesion("Bearer $token").awaitResponse()
    }
}
