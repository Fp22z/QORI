package com.qori.app.repository

import com.qori.app.data.model.CrearGrupoRequest
import com.qori.app.data.model.GastoGrupoRequest
import com.qori.app.data.model.InvitarGrupoRequest
import com.qori.app.data.model.LiquidarGrupoRequest
import com.qori.app.data.model.RecibirGrupoRequest
import com.qori.app.data.model.ResponderGrupoRequest
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import retrofit2.Response

internal class GruposRepository(private val api: ApiService) {
    suspend fun listar(token: String) = leer(api.listarGrupos(token))
    suspend fun consultar(token: String, grupo: String) = leer(api.detalleGrupo(token, grupo))
    suspend fun crear(token: String, datos: CrearGrupoRequest) = leer(api.crearGrupo(token, datos))
    suspend fun invitar(token: String, grupo: String, correo: String) =
        leer(api.invitarGrupo(token, grupo, InvitarGrupoRequest(correo)))

    suspend fun responder(token: String, grupo: String, aceptar: Boolean) =
        leer(api.responderGrupo(token, grupo, ResponderGrupoRequest(aceptar)))

    suspend fun gasto(token: String, grupo: String, datos: GastoGrupoRequest) =
        leer(api.registrarGastoGrupo(token, grupo, datos))

    suspend fun liquidar(token: String, grupo: String, datos: LiquidarGrupoRequest) =
        leer(api.liquidarGrupo(token, grupo, datos))

    suspend fun recibir(token: String, grupo: String, liquidacion: String, datos: RecibirGrupoRequest) =
        leer(api.recibirGrupo(token, grupo, liquidacion, datos))

    suspend fun cuentas(token: String) = leer(api.listAccounts(token))
    suspend fun categorias(token: String, tipo: String) = leer(api.listCategories(token, tipo))

    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}
