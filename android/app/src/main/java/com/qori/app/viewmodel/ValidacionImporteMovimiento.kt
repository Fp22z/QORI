package com.qori.app.viewmodel

private val formatoImporte = Regex("[0-9]{1,17}([.][0-9]{1,2})?")

// Aceptamos coma o punto como separador decimal.
internal fun normalizarImporteMovimiento(texto: String): String = texto.trim().replace(',', '.')

internal fun errorImporteMovimiento(importe: String): String? = when {
    importe.isEmpty() -> "Ingresa el importe."
    importe.startsWith('-') -> "El importe debe ser mayor que cero."
    !formatoImporte.matches(importe) -> "Usa un importe como 12,50, con hasta 17 dígitos enteros y 2 decimales."
    importe.toBigDecimal().signum() == 0 -> "El importe debe ser mayor que cero."
    else -> null
}
