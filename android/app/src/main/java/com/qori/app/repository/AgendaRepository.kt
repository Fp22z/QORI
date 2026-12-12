package com.qori.app.repository

import com.qori.app.data.model.ProgramacionRequest
import com.qori.app.data.model.RevisarOcurrenciaRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response
import java.time.YearMonth

internal class AgendaRepository(private val api: ApiService) {
    // Consulta las ocurrencias de agenda del mes indicado y valida la respuesta.
    suspend fun consultar(token: String, mes: YearMonth) = leer(
        api.consultarAgenda(token, mes.atDay(1).toString(), mes.atEndOfMonth().toString())
    )

    // Obtiene y valida las cuentas disponibles para programar un movimiento.
    suspend fun cuentas(token: String) = leer(api.listAccounts(token))
    // Obtiene y valida las categorías del tipo de movimiento solicitado.
    suspend fun categorias(token: String, tipo: String) = leer(api.listCategories(token, tipo))

    // Envía la programación del movimiento y propaga los errores de la respuesta.
    suspend fun programar(token: String, datos: ProgramacionRequest) {
        verificar(api.programarMovimiento(token, datos))
    }

    // Confirma o descarta la ocurrencia seleccionada y valida la respuesta.
    suspend fun revisar(token: String, id: String, confirmar: Boolean) {
        verificar(api.revisarOcurrencia(token, id, RevisarOcurrenciaRequest(confirmar)))
    }

    // Comprueba el código HTTP y propaga un error si la operación no tuvo éxito.
    private fun verificar(respuesta: Response<*>) {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
    }

    // Valida el código HTTP y devuelve el cuerpo obligatorio de la respuesta.
    private fun <T> leer(respuesta: Response<T>): T {
        verificar(respuesta)
        return requireNotNull(respuesta.body())
    }
}
