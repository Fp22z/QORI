package com.qori.app.data.model

import com.google.gson.annotations.SerializedName

data class UpdateAccountRequest(val name: String, val type: String)

data class AccountEditResponse(
    val id: String,
    val name: String,
    val type: String,
    val currency: String,
    @SerializedName("opening_on") val openingOn: String
)
