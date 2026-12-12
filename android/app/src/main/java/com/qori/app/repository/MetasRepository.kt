package com.qori.app.repository

import com.qori.app.data.model.CrearMetaRequest
import com.qori.app.data.model.EditarMetaRequest
import com.qori.app.data.model.ReservarMetaRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class MetasRepository(private val api: ApiService) {
    // Consulta desde el repositorio y procesa la respuesta del servicio.
    suspend fun consultar(token: String) = leer(api.listGoals(token))

    // Crea desde el repositorio y procesa la respuesta del servicio.
    suspend fun crear(token: String, datos: CrearMetaRequest) = leer(api.createGoal(token, datos))

    // Edita desde el repositorio y procesa la respuesta del servicio.
    suspend fun editar(token: String, id: String, datos: EditarMetaRequest) =
        leer(api.updateGoal(token, id, datos))

    // Reserva desde el repositorio y procesa la respuesta del servicio.
    suspend fun reservar(token: String, metaId: String, datos: ReservarMetaRequest) =
        leer(api.reserveForGoal(token, metaId, datos))

    // Obtiene los saldos disponibles para elegir la cuenta de una reserva de meta.
    suspend fun saldosParaReserva(token: String) = leer(api.listBalances(token)).accounts

    // Valida el código HTTP y devuelve el cuerpo obligatorio de la respuesta.
    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}
