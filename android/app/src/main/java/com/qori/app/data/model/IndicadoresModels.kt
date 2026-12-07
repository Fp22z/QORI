package com.qori.app.data.model

import java.math.BigDecimal
import java.time.LocalDate

data class RangoIndicadores(val desde: LocalDate, val hasta: LocalDate)

data class IndicadorMoneda(
    val moneda: String,
    val ingresos: BigDecimal,
    val gastos: BigDecimal,
    val balance: BigDecimal,
    val movimientos: Long
)

data class IndicadoresResponse(
    val desde: String,
    val hasta: String,
    val indicadores: List<IndicadorMoneda>
)
