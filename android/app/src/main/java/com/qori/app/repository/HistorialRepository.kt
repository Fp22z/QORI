package com.qori.app.repository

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
        val cuentas: List<CuentaHistorial>?
    )

    suspend fun anular(token: String, id: String) {
        val respuesta = apiService.cancelMovement(token, id)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        require(respuesta.code() == 204)
    }

    suspend fun consultar(
        token: String,
        filtros: FiltrosHistorial,
        cursor: CursorHistorial? = null
    ): Pagina {
        val respuesta = apiService.listMovements(
            token, filtros.tipo, filtros.cuentaId, filtros.desde?.toString(), filtros.hasta?.toString(),
            cursor?.occurredOn, cursor?.id, incluirCuentas = cursor == null
        )
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        val datos = requireNotNull(respuesta.body())
        val movimientos = requireNotNull(datos.items).map { fila ->
            val movimiento = requireNotNull(fila)
            validarUuid(movimiento.id)
            LocalDate.parse(movimiento.occurredOn)
            validarCuenta(movimiento.account)
            require(movimiento.type == "INCOME" || movimiento.type == "EXPENSE")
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
        return Pagina(movimientos, datos.nextCursor, cuentas)
    }

    private fun validarCuenta(cuenta: CuentaHistorial) {
        validarUuid(cuenta.id)
        require(cuenta.name.isNotBlank() && (cuenta.currency == "PEN" || cuenta.currency == "USD"))
    }

    private fun validarUuid(id: String) {
        require(UUID.fromString(id).toString().equals(id, ignoreCase = true))
    }
}
