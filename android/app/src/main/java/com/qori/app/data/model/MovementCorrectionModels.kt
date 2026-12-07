package com.qori.app.data.model

import com.google.gson.annotations.SerializedName
import java.math.BigDecimal

data class MovementCorrectionResponse(
    val id: String,
    val type: String,
    val account: CuentaHistorial,
    @SerializedName("opening_on") val openingOn: String,
    @SerializedName("category_id") val categoryId: String,
    val category: String?,
    @SerializedName("occurred_on") val occurredOn: String,
    val amount: BigDecimal,
    val revision: String
)

data class CorrectMovementRequest(
    val revision: String,
    @SerializedName("category_id") val categoryId: String,
    @SerializedName("occurred_on") val occurredOn: String,
    val amount: String
)
