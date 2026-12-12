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
    // Lista desde el repositorio y procesa la respuesta del servicio.
    suspend fun listar(token: String) = leer(api.listarGrupos(token))
    // Consulta desde el repositorio y procesa la respuesta del servicio.
    suspend fun consultar(token: String, grupo: String) = leer(api.detalleGrupo(token, grupo))
    // Crea desde el repositorio y procesa la respuesta del servicio.
    suspend fun crear(token: String, datos: CrearGrupoRequest) = leer(api.crearGrupo(token, datos))
    // Invita desde el repositorio y procesa la respuesta del servicio.
    suspend fun invitar(token: String, grupo: String, correo: String) =
        leer(api.invitarGrupo(token, grupo, InvitarGrupoRequest(correo)))

    // Responde desde el repositorio y procesa la respuesta del servicio.
    suspend fun responder(token: String, grupo: String, aceptar: Boolean) =
        leer(api.responderGrupo(token, grupo, ResponderGrupoRequest(aceptar)))

    // Registra un gasto compartido y valida la respuesta del servidor.
    suspend fun gasto(token: String, grupo: String, datos: GastoGrupoRequest) =
        leer(api.registrarGastoGrupo(token, grupo, datos))

    // Liquida desde el repositorio y procesa la respuesta del servicio.
    suspend fun liquidar(token: String, grupo: String, datos: LiquidarGrupoRequest) =
        leer(api.liquidarGrupo(token, grupo, datos))

    // Recibe desde el repositorio y procesa la respuesta del servicio.
    suspend fun recibir(token: String, grupo: String, liquidacion: String, datos: RecibirGrupoRequest) =
        leer(api.recibirGrupo(token, grupo, liquidacion, datos))

    // Obtiene las cuentas disponibles para las operaciones del grupo.
    suspend fun cuentas(token: String) = leer(api.listAccounts(token))
    // Obtiene las categorías del tipo solicitado para los gastos del grupo.
    suspend fun categorias(token: String, tipo: String) = leer(api.listCategories(token, tipo))

    // Valida el código HTTP y devuelve el cuerpo obligatorio de la respuesta.
    private fun <T> leer(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
}
