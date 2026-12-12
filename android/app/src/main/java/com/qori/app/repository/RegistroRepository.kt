package com.qori.app.repository

import com.qori.app.data.model.RegistroRequest
import com.qori.app.data.model.RegistroResponse
import com.qori.app.data.remote.RetrofitClient
import retrofit2.Call

class RegistroRepository {

    // Registra usuario desde el repositorio y procesa la respuesta del servicio.
    fun registrarUsuario(datos: RegistroRequest): Call<RegistroResponse> {
        return RetrofitClient.apiService.registrarUsuario(datos)
    }
}
