package com.qori.app.repository

import com.qori.app.data.model.AvisoPresupuesto
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class ReportesRepository(private val api: ApiService) {
    suspend fun consultar(token: String, tipo: String, desde: String, hasta: String, moneda: String, grupo: String?) =
        leer(api.consultarReporte(token, tipo, desde, hasta, moneda, grupo))

    suspend fun grupos(token: String) = leer(api.listarGrupos(token)).filter { it.membresia == "ACTIVE" }

    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}

internal class AlertasRepository(private val api: ApiService) {
    suspend fun listar(token: String): List<AvisoPresupuesto> {
        val respuesta = api.listarAlertas(token)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }

    suspend fun marcarLeida(token: String, id: String) {
        val respuesta = api.leerAlerta(token, id)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
    }
}
