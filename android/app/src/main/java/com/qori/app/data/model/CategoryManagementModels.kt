package com.qori.app.data.model

import com.google.gson.annotations.SerializedName

data class ManagedCategory(
    val id: String,
    val name: String,
    @SerializedName("is_system") val isSystem: Boolean,
    val status: String
) {
    val esEditable: Boolean get() = !isSystem && status == "ACTIVE"
}

data class CreateCategoryRequest(val name: String, val type: String)
data class RenameCategoryRequest(val name: String)
