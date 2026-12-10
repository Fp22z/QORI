package com.qori.app.repository

import com.qori.app.data.model.CrearMetaRequest
import com.qori.app.data.model.EditarMetaRequest
import com.qori.app.data.model.ReservarMetaRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class MetasRepository(private val api: ApiService) {
    suspend fun consultar(token: String) = leer(api.listGoals(token))

    suspend fun crear(token: String, datos: CrearMetaRequest) = leer(api.createGoal(token, datos))

    suspend fun editar(token: String, id: String, datos: EditarMetaRequest) =
        leer(api.updateGoal(token, id, datos))

    suspend fun reservar(token: String, metaId: String, datos: ReservarMetaRequest) =
        leer(api.reserveForGoal(token, metaId, datos))

    suspend fun saldosParaReserva(token: String) = leer(api.listBalances(token)).accounts

    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}
