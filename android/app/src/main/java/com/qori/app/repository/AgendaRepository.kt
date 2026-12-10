package com.qori.app.repository

import com.qori.app.data.model.ProgramacionRequest
import com.qori.app.data.model.RevisarOcurrenciaRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response
import java.time.YearMonth

internal class AgendaRepository(private val api: ApiService) {
    suspend fun consultar(token: String, mes: YearMonth) = leer(
        api.consultarAgenda(token, mes.atDay(1).toString(), mes.atEndOfMonth().toString())
    )

    suspend fun cuentas(token: String) = leer(api.listAccounts(token))
    suspend fun categorias(token: String, tipo: String) = leer(api.listCategories(token, tipo))

    suspend fun programar(token: String, datos: ProgramacionRequest) {
        verificar(api.programarMovimiento(token, datos))
    }

    suspend fun revisar(token: String, id: String, confirmar: Boolean) {
        verificar(api.revisarOcurrencia(token, id, RevisarOcurrenciaRequest(confirmar)))
    }

    private fun verificar(respuesta: Response<*>) {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
    }

    private fun <T> leer(respuesta: Response<T>): T {
        verificar(respuesta)
        return requireNotNull(respuesta.body())
    }
}
