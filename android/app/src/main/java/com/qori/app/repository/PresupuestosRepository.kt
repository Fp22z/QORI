package com.qori.app.repository

import com.qori.app.data.model.CrearPresupuestoRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class PresupuestosRepository(private val apiService: ApiService) {
    suspend fun consultar(token: String) = leer(apiService.listBudgets(token))

    suspend fun categoriasGasto(token: String) = leer(apiService.listCategories(token, "EXPENSE"))

    suspend fun cuentasActivas(token: String) = leer(apiService.listAccounts(token))

    suspend fun crear(token: String, presupuesto: CrearPresupuestoRequest) =
        leer(apiService.createBudget(token, presupuesto))

    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}
