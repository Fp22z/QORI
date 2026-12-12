package com.qori.app.ui.screens

import com.qori.app.viewmodel.ResultadoReporte

// "HU 40 aquí empieza"
// Genera el CSV del reporte aplicando los encabezados y etiquetas proporcionados.
internal fun reporteCsv(reporte: ResultadoReporte, encabezados: List<String>, etiqueta: (String) -> String): String {
    val filas = reporte.filas.map { dato ->
        listOf(
            reporte.desde, reporte.hasta, dato.fecha, etiqueta(dato.tipo), dato.moneda, dato.nombre,
            dato.detalle, dato.grupo, dato.pagador, dato.participante, dato.importe.toPlainString(),
            dato.limite?.toPlainString(), dato.restante?.toPlainString(), dato.porcentaje?.toPlainString()
        )
    }
    return (listOf(encabezados) + filas).joinToString("\r\n", postfix = "\r\n") { campos ->
        campos.mapIndexed { indice, campo ->
            var texto = campo.orEmpty()
            // Los nombres escritos por el usuario se abren como texto en Excel.
            if (indice in 5..9 && texto.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) {
                texto = "'$texto"
            }
            "\"${texto.replace("\"", "\"\"")}\""
        }.joinToString(",")
    }
}
