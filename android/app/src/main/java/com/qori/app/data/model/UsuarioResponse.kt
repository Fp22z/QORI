package com.qori.app.data.model

data class UsuarioResponse(
    val user_id: String,
    val correo: String,
    val nombre: String,
    val preferred_language: String? = null
)
