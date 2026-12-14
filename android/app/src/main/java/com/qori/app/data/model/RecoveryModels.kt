package com.qori.app.data.model

// HU11 - Recuperar contraseña: POST /recuperacion/solicitar y /recuperacion/restablecer
data class RecoveryRequest(
    val correo: String,
    val desafio: String
)

data class ResetPasswordRequest(
    val codigo: String,
    val verificador: String,
    val nueva_contrasena: String
)

data class RecoveryResponse(
    val estado: String,
    val mensaje: String
)
