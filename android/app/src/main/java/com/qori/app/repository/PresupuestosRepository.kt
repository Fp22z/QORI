package com.qori.app.repository

import com.google.gson.JsonParser
import com.qori.app.data.model.CrearPresupuestoRequest
import com.qori.app.data.model.EditarPresupuestoRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class PresupuestosRepository(private val apiService: ApiService) {
    // Consulta desde el repositorio y procesa la respuesta del servicio.
    suspend fun consultar(token: String) = leer(apiService.listBudgets(token))

    // Consulta ejecucion desde el repositorio y procesa la respuesta del servicio.
    suspend fun consultarEjecucion(token: String, id: String) = leer(apiService.budgetExecution(token, id))

    // Obtiene las categorías activas de gasto para crear o editar un presupuesto.
    suspend fun categoriasGasto(token: String) = leer(apiService.listCategories(token, "EXPENSE"))

    // Obtiene las cuentas activas disponibles para limitar un presupuesto.
    suspend fun cuentasActivas(token: String) = leer(apiService.listAccounts(token))

    // Crea desde el repositorio y procesa la respuesta del servicio.
    suspend fun crear(token: String, presupuesto: CrearPresupuestoRequest) =
        leer(apiService.createBudget(token, presupuesto))

    // Edita desde el repositorio y procesa la respuesta del servicio.
    suspend fun editar(token: String, id: String, presupuesto: EditarPresupuestoRequest) {
        comprobarRespuesta(apiService.editBudget(token, id, presupuesto))
    }

    // Desactiva desde el repositorio y procesa la respuesta del servicio.
    suspend fun desactivar(token: String, id: String) {
        comprobarRespuesta(apiService.deactivateBudget(token, id))
    }

    // Restaura desde el repositorio y procesa la respuesta del servicio.
    suspend fun restaurar(token: String, id: String) {
        comprobarRespuesta(apiService.restoreBudget(token, id))
    }

    // Valida el código HTTP y devuelve el cuerpo obligatorio de la respuesta.
    private fun <T> leer(respuesta: Response<T>): T {
        comprobarRespuesta(respuesta)
        return requireNotNull(respuesta.body())
    }

    // Valida los códigos HTTP y convierte los rechazos en errores de dominio.
    private fun comprobarRespuesta(respuesta: Response<*>) {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
    }
}

// Extrae y presenta el detalle del límite presupuestario rechazado por el servidor.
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
