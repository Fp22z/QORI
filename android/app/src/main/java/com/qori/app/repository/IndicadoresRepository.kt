package com.qori.app.repository

import com.qori.app.data.model.IndicadoresResponse
import com.qori.app.data.model.RangoIndicadores
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException

internal class IndicadoresRepository(private val apiService: ApiService) {
    // Consulta desde el repositorio y procesa la respuesta del servicio.
    suspend fun consultar(token: String, rango: RangoIndicadores): IndicadoresResponse {
        val desde = rango.desde.toString()
        val hasta = rango.hasta.toString()
        val respuesta = apiService.listIndicators(token, desde, hasta)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        val datos = requireNotNull(respuesta.body())
        require(datos.desde == desde && datos.hasta == hasta)
        require(datos.indicadores.map { it.moneda }.toSet().size == datos.indicadores.size)
        require(datos.indicadores.all {
            (it.moneda == "PEN" || it.moneda == "USD") && it.movimientos >= 0 &&
                it.ingresos.signum() >= 0 && it.gastos.signum() >= 0 &&
                it.ingresos.subtract(it.gastos).compareTo(it.balance) == 0
        })
        return datos
    }
}
