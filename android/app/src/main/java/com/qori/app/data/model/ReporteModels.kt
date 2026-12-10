package com.qori.app.data.model

import java.math.BigDecimal

data class FilaReporte(
    val tipo: String,
    val moneda: String,
    val importe: BigDecimal,
    val porcentaje: BigDecimal?,
    val limite: BigDecimal?,
    val restante: BigDecimal?,
    val nombre: String?,
    val fecha: String?,
    val detalle: String?,
    val grupo: String?,
    val pagador: String?,
    val participante: String?
)

data class AvisoPresupuesto(
    val id: String,
    val categoria: String?,
    val umbral: Int,
    val ejecutado: BigDecimal,
    val limite: BigDecimal,
    val moneda: String,
    val fecha: String,
    val leida: Boolean
)
