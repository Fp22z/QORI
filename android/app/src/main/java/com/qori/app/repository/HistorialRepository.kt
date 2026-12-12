package com.qori.app.repository

import com.qori.app.data.model.CategoriaHistorial
import com.qori.app.data.model.CuentaHistorial
import com.qori.app.data.model.CursorHistorial
import com.qori.app.data.model.FiltrosHistorial
import com.qori.app.data.model.MovimientoHistorial
import com.qori.app.data.remote.ApiService
import retrofit2.HttpException
import java.time.LocalDate
import java.util.UUID

internal class HistorialRepository(private val apiService: ApiService) {

    data class Pagina(
        val movimientos: List<MovimientoHistorial>,
        val siguiente: CursorHistorial?,
        val cuentas: List<CuentaHistorial>?,
        val categorias: List<CategoriaHistorial>?
    )

    // Anula el movimiento indicado y valida el resultado del servidor.
    suspend fun anular(token: String, id: String) {
        val respuesta = apiService.cancelMovement(token, id)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        require(respuesta.code() == 204)
    }

    // Consulta desde el repositorio y procesa la respuesta del servicio.
    suspend fun consultar(
        token: String,
        filtros: FiltrosHistorial,
        cursor: CursorHistorial? = null
    ): Pagina {
        val desde = filtros.desde?.toString()
        val hasta = filtros.hasta?.toString()
        val respuesta = if (filtros.tipo == "TRANSFER") {
            apiService.listTransfers(
                token, filtros.cuentaId, desde, hasta, cursor?.occurredOn, cursor?.id, cursor == null
            )
        } else {
            apiService.listMovements(
                token, filtros.tipo, filtros.cuentaId, desde, hasta, cursor?.occurredOn, cursor?.id,
                cursor == null, filtros.categoriaId, true.takeIf { cursor == null }
            )
        }
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        val datos = requireNotNull(respuesta.body())
        val movimientos = requireNotNull(datos.items).map { fila ->
            val movimiento = requireNotNull(fila)
            validarUuid(movimiento.id)
            LocalDate.parse(movimiento.occurredOn)
            validarCuenta(movimiento.account)
            if (filtros.tipo == "TRANSFER") {
                require(movimiento.type == "TRANSFER")
                validarCuenta(requireNotNull(movimiento.toAccount))
            } else {
                require(movimiento.type == "INCOME" || movimiento.type == "EXPENSE")
            }
            require(movimiento.status == "CONFIRMED" || movimiento.status == "CANCELLED")
            require(movimiento.amount.signum() > 0 && movimiento.amount.scale() <= 2)
            movimiento
        }
        require(movimientos.map { it.id }.toSet().size == movimientos.size)
        val cuentas = if (cursor == null) {
            requireNotNull(datos.accounts).map { cuenta ->
                requireNotNull(cuenta).also(::validarCuenta)
            }
        } else null

        datos.nextCursor?.let { siguiente ->
            val ultimo = requireNotNull(movimientos.lastOrNull())
            require(siguiente == CursorHistorial(ultimo.occurredOn, ultimo.id) && siguiente != cursor)
        }
        return Pagina(movimientos, datos.nextCursor, cuentas, datos.categories)
    }

    // Verifica que la cuenta indicada sea válida para la operación solicitada.
    private fun validarCuenta(cuenta: CuentaHistorial) {
        validarUuid(cuenta.id)
        require(cuenta.name.isNotBlank() && (cuenta.currency == "PEN" || cuenta.currency == "USD"))
    }

    // Comprueba que el identificador tenga un formato UUID válido.
    private fun validarUuid(id: String) {
        require(UUID.fromString(id).toString().equals(id, ignoreCase = true))
    }
}
