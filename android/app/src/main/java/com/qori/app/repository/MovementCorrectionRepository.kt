package com.qori.app.repository

import com.qori.app.data.model.CorrectMovementRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class MovementCorrectionRepository(private val apiService: ApiService) {
    suspend fun cargar(token: String, id: String) =
        leer(apiService.getMovementForCorrection(token, id))

    suspend fun categorias(token: String, tipo: String) = leer(apiService.listCategories(token, tipo))

    suspend fun guardar(token: String, id: String, datos: CorrectMovementRequest) =
        leer(apiService.correctMovement(token, id, datos))

    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}
