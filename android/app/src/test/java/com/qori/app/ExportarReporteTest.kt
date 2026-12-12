package com.qori.app

import com.qori.app.data.model.FilaReporte
import com.qori.app.ui.screens.reporteCsv
import com.qori.app.viewmodel.ResultadoReporte
import com.qori.app.viewmodel.TipoReporte
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class ExportarReporteTest {
    private val titulos = listOf(
        "Desde", "Hasta", "Fecha", "Tipo", "Moneda", "Concepto", "Cuenta", "Grupo",
        "Pagador", "Participante", "Importe", "Límite", "Restante", "Porcentaje"
    )

    // Verifica el comportamiento: hu 40 conserva el período la moneda el importe y los encabezados.
    @Test
    fun hu40ConservaElPeriodoLaMonedaElImporteYLosEncabezados() {
        val reporte = resultado(nombre = "Comida", importe = "-12.30")
        val filas = reporteCsv(reporte, titulos) { "Gasto" }.trimEnd().split("\r\n")
        assertEquals(titulos.joinToString(",") { "\"$it\"" }, filas[0])
        assertEquals(
            "\"2026-12-01\",\"2026-12-09\",\"2026-12-03\",\"Gasto\",\"USD\",\"Comida\",\"\",\"\",\"\",\"\",\"-12.30\",\"\",\"\",\"\"",
            filas[1]
        )
        assertEquals(2, filas.size)
    }

    // Verifica el comportamiento: hu 40 escapa comillas y conserva los nombres como texto.
    @Test
    fun hu40EscapaComillasYConservaLosNombresComoTexto() {
        val reporte = resultado(nombre = "=Nombre(\"x,y\")", importe = "10.25")
        val csv = reporteCsv(reporte, titulos) { "Gasto" }
        assertTrue(csv.contains("\"'=Nombre(\"\"x,y\"\")\""))
        assertTrue(csv.contains("\"10.25\""))
    }

    // Prepara o comprueba el escenario de prueba para resultado.
    private fun resultado(nombre: String, importe: String) = ResultadoReporte(
        tipo = TipoReporte.MOVIMIENTOS,
        desde = "2026-12-01",
        hasta = "2026-12-09",
        moneda = "USD",
        grupo = null,
        filas = listOf(
            FilaReporte(
                tipo = "EXPENSE_CATEGORY", moneda = "USD", importe = BigDecimal(importe),
                porcentaje = null, limite = null, restante = null, nombre = nombre,
                fecha = "2026-12-03", detalle = null, grupo = null, pagador = null, participante = null
            )
        )
    )
}