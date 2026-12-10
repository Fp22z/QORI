package com.qori.app.data.model

import com.google.gson.annotations.SerializedName
import java.math.BigDecimal

data class CrearPresupuestoRequest(
    @SerializedName("category_id") val categoriaId: String?,
    @SerializedName("month_start") val inicioMes: String,
    @SerializedName("currency") val moneda: String,
    @SerializedName("amount") val limite: String,
    @SerializedName("account_id") val cuentaId: String? = null,
    val general: Boolean? = null
)

data class PresupuestoResponse(
    val id: String,
    @SerializedName("category_id") val categoriaId: String?,
    @SerializedName("category_name") val categoria: String?,
    @SerializedName("month_start") val inicioMes: String,
    @SerializedName("currency") val moneda: String,
    @SerializedName("amount") val limite: BigDecimal,
    @SerializedName("status") val estado: String,
    @SerializedName("account_id") val cuentaId: String? = null,
    @SerializedName("account_name") val cuenta: String? = null
)

data class EjecucionPresupuestoResponse(
    val limite: BigDecimal,
    val ejecutado: BigDecimal,
    val restante: BigDecimal,
    val porcentaje: BigDecimal,
    val moneda: String
)

data class EditarPresupuestoRequest(
    @SerializedName("amount") val limite: String,
    @SerializedName("previous_amount") val limiteAnterior: String
)
