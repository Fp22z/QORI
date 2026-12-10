package com.qori.app.data.model

import com.google.gson.annotations.SerializedName
import java.math.BigDecimal
import java.time.LocalDate

data class FiltrosHistorial(
    val tipo: String? = null,
    val cuentaId: String? = null,
    val desde: LocalDate? = null,
    val hasta: LocalDate? = null,
    val categoriaId: String? = null
)

data class CategoriaHistorial(val id: String, val name: String, val type: String)

data class CuentaHistorial(val id: String, val name: String, val currency: String)

data class MovimientoHistorial(
    val id: String,
    val type: String,
    @SerializedName("occurred_on") val occurredOn: String,
    val amount: BigDecimal,
    val account: CuentaHistorial,
    val category: String?,
    val description: String?,
    val status: String,
    @SerializedName("can_manage") val canManage: Boolean,
    @SerializedName("to_account") val toAccount: CuentaHistorial? = null
) {
    val esAnulado: Boolean get() = status == "CANCELLED"
    val permiteCambios: Boolean get() = status == "CONFIRMED" && canManage && type != "TRANSFER"
}

data class CursorHistorial(@SerializedName("occurred_on") val occurredOn: String, val id: String)

data class HistorialResponse(
    val items: List<MovimientoHistorial?>?,
    @SerializedName("next_cursor") val nextCursor: CursorHistorial?,
    val accounts: List<CuentaHistorial?>?,
    val categories: List<CategoriaHistorial>? = null
)
