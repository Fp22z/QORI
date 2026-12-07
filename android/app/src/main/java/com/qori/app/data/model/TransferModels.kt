package com.qori.app.data.model

import com.google.gson.annotations.SerializedName

data class TransferRequest(
    @SerializedName("from_account_id") val origin: String,
    @SerializedName("to_account_id") val target: String,
    val amount: String,
    val description: String?,
    @SerializedName("request_id") val requestId: String
)

data class TransferConfirmation(val resultado: String, val id: String?, val estado: String?)
