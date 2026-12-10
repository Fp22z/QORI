package com.qori.app.repository

import com.google.gson.JsonParser
import com.qori.app.data.model.CrearPresupuestoRequest
import com.qori.app.data.model.EditarPresupuestoRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class PresupuestosRepository(private val apiService: ApiService) {
    suspend fun consultar(token: String) = leer(apiService.listBudgets(token))

    suspend fun consultarEjecucion(token: String, id: String) = leer(apiService.budgetExecution(token, id))

    suspend fun categoriasGasto(token: String) = leer(apiService.listCategories(token, "EXPENSE"))

    suspend fun cuentasActivas(token: String) = leer(apiService.listAccounts(token))

    suspend fun crear(token: String, presupuesto: CrearPresupuestoRequest) =
        leer(apiService.createBudget(token, presupuesto))

    suspend fun editar(token: String, id: String, presupuesto: EditarPresupuestoRequest) {
        comprobarRespuesta(apiService.editBudget(token, id, presupuesto))
    }

    suspend fun desactivar(token: String, id: String) {
        comprobarRespuesta(apiService.deactivateBudget(token, id))
    }

    suspend fun restaurar(token: String, id: String) {
        comprobarRespuesta(apiService.restoreBudget(token, id))
    }

    private fun <T> leer(respuesta: Response<T>): T {
        comprobarRespuesta(respuesta)
        return requireNotNull(respuesta.body())
    }

    private fun comprobarRespuesta(respuesta: Response<*>) {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
    }
}

internal fun mensajeLimitePresupuestario(error: HttpException): String? {
    if (error.code() != 422) return null
    return runCatching {
        val cuerpo = error.response()?.errorBody()?.use { it.string() } ?: return null
        val detalle = JsonParser.parseString(cuerpo).asJsonObject.getAsJsonObject("detail")
        if (detalle.get("code").asString == "LIMITE_PRESUPUESTARIO_INCOHERENTE") {
            detalle.get("mensaje").asString.takeIf { it.isNotBlank() }
        } else null
    }.getOrNull()
}
