package com.qori.app.repository

import com.qori.app.data.model.AvisoPresupuesto
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class ReportesRepository(private val api: ApiService) {
    // Consulta desde el repositorio y procesa la respuesta del servicio.
    suspend fun consultar(token: String, tipo: String, desde: String, hasta: String, moneda: String, grupo: String?) =
        leer(api.consultarReporte(token, tipo, desde, hasta, moneda, grupo))

    // Obtiene únicamente los grupos con membresía activa.
    suspend fun grupos(token: String) = leer(api.listarGrupos(token)).filter { it.membresia == "ACTIVE" }

    // Valida el código HTTP y devuelve el cuerpo obligatorio de la respuesta.
    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}

internal class AlertasRepository(private val api: ApiService) {
    // Obtiene las alertas de presupuesto que se mostrarán al usuario.
    suspend fun listar(token: String): List<AvisoPresupuesto> {
        val respuesta = api.listarAlertas(token)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }

    // Marca la alerta seleccionada como leída en el servidor.
    suspend fun marcarLeida(token: String, id: String) {
        val respuesta = api.leerAlerta(token, id)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
    }
}
