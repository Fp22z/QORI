package com.qori.app.data.model

data class ProgramacionRequest(
    val solicitud_id: String,
    val cuenta_id: String,
    val categoria_id: String,
    val tipo: String,
    val importe: String,
    val descripcion: String,
    val fecha: String,
    val frecuencia: String
)

data class RevisarOcurrenciaRequest(val confirmar: Boolean)

data class RegistroAgenda(
    val id: String,
    val fecha: String,
    val estado: String,
    val tipo: String,
    val importe: String,
    val moneda: String,
    val descripcion: String?,
    val cuenta: String,
    val categoria: String?,
    val fecha_programada: String? = null
)
