package com.qori.app.repository

import com.qori.app.data.model.CorrectMovementRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class MovementCorrectionRepository(private val apiService: ApiService) {
    // Carga desde el repositorio y procesa la respuesta del servicio.
    suspend fun cargar(token: String, id: String) =
        leer(apiService.getMovementForCorrection(token, id))

    // Obtiene las categorías del tipo indicado para corregir el movimiento.
    suspend fun categorias(token: String, tipo: String) = leer(apiService.listCategories(token, tipo))

    // Guarda desde el repositorio y procesa la respuesta del servicio.
    suspend fun guardar(token: String, id: String, datos: CorrectMovementRequest) =
        leer(apiService.correctMovement(token, id, datos))

    // Valida el código HTTP y devuelve el cuerpo obligatorio de la respuesta.
    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}
