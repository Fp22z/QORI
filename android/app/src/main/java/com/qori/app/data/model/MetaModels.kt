package com.qori.app.data.model

import com.google.gson.annotations.SerializedName
import java.math.BigDecimal

data class MetaResponse(
    val id: String,
    @SerializedName("name") val nombre: String,
    @SerializedName("target_amount") val objetivo: BigDecimal,
    @SerializedName("currency") val moneda: String,
    @SerializedName("status") val estado: String,
    @SerializedName("reserved_amount") val reservado: BigDecimal? = null,
    @SerializedName("progress_percent") val porcentaje: BigDecimal? = null
)

data class CrearMetaRequest(
    @SerializedName("name") val nombre: String,
    @SerializedName("target_amount") val objetivo: String,
    @SerializedName("currency") val moneda: String,
    @SerializedName("request_id") val solicitudId: String
)

data class ReservarMetaRequest(
    @SerializedName("account_id") val cuentaId: String,
    @SerializedName("amount") val importe: String,
    @SerializedName("request_id") val solicitudId: String
)

data class ReservaMetaResponse(
    val id: String,
    @SerializedName("goal_id") val metaId: String,
    @SerializedName("account_id") val cuentaId: String,
    @SerializedName("amount") val importe: BigDecimal
)

data class EditarMetaRequest(
    @SerializedName("name") val nombre: String,
    @SerializedName("target_amount") val objetivo: String
)
