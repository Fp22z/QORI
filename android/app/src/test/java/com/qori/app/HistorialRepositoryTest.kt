package com.qori.app

import com.qori.app.data.model.CursorHistorial
import com.qori.app.data.model.FiltrosHistorial
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.HistorialRepository
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.math.BigDecimal
import java.time.LocalDate

class HistorialRepositoryTest {
    // Verifica el comportamiento: envía filtros por get y lee importe sin perder precision.
    @Test
    fun enviaFiltrosPorGetYLeeImporteSinPerderPrecision() = runBlocking {
        val filtros = FiltrosHistorial("EXPENSE", CUENTA, LocalDate.parse(DIA), LocalDate.parse(DIA))
        val (repo, solicitudes) = escenario(200, pagina(item, cuentas = "[$cuenta]"))

        val resultado = repo.consultar("Bearer prueba", filtros)

        val solicitud = solicitudes.single()
        val url = solicitud.url()
        assertEquals("GET", solicitud.method())
        assertEquals("/movimientos", url.encodedPath())
        assertEquals("Bearer prueba", solicitud.header("Authorization"))
        assertEquals("EXPENSE", url.queryParameter("tipo"))
        assertEquals(CUENTA, url.queryParameter("cuenta_id"))
        assertEquals(DIA, url.queryParameter("desde"))
        assertEquals(DIA, url.queryParameter("hasta"))
        assertEquals("true", url.queryParameter("incluir_cuentas"))
        assertEquals("USD", resultado.cuentas!!.single().currency)
        assertEquals(BigDecimal("900719925474099.01"), resultado.movimientos.single().amount)
    }

    // Verifica el comportamiento: envía el cursor sin pedir las cuentas otra vez.
    @Test
    fun enviaElCursorSinPedirLasCuentasOtraVez() = runBlocking {
        val (repo, solicitudes) = escenario(200, pagina("", cuentas = "null"))

        val resultado = repo.consultar("Bearer prueba", FiltrosHistorial(), CursorHistorial(DIA, ID))

        val url = solicitudes.single().url()
        assertEquals(DIA, url.queryParameter("antes_fecha"))
        assertEquals(ID, url.queryParameter("antes_id"))
        assertEquals("false", url.queryParameter("incluir_cuentas"))
        assertTrue(resultado.movimientos.isEmpty())
        assertNull(resultado.siguiente)
    }

    // Verifica el comportamiento: admite historial vacío y rechaza respuestas incompletas.
    @Test
    fun admiteHistorialVacioYRechazaRespuestasIncompletas() = runBlocking {
        val (vacio, _) = escenario(200, pagina(""))
        assertTrue(vacio.consultar("Bearer prueba", FiltrosHistorial()).movimientos.isEmpty())

        for (cuerpo in listOf("{}", pagina("null"), pagina(item, """{"occurred_on":"$DIA","id":"$CUENTA"}"""))) {
            val (repo, _) = escenario(200, cuerpo)
            try {
                repo.consultar("Bearer prueba", FiltrosHistorial())
                fail("Se aceptó una respuesta incorrecta")
            } catch (_: IllegalArgumentException) {
                // La UI distingue una respuesta inválida de un historial vacío.
            }
        }
    }

    // Verifica el comportamiento: propaga los códigos 401 y 503.
    @Test
    fun propagaLosCodigos401Y503() = runBlocking {
        for (codigo in listOf(401, 503)) {
            val (repo, _) = escenario(codigo, "{}")
            try {
                repo.consultar("Bearer prueba", FiltrosHistorial())
                fail("Se aceptó un error HTTP")
            } catch (e: HttpException) {
                assertEquals(codigo, e.code())
            }
        }
    }

    // Prepara o comprueba el escenario de prueba para escenario.
    private fun escenario(codigo: Int, body: String): Pair<HistorialRepository, List<Request>> {
        val solicitudes = mutableListOf<Request>()
        val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1)
                .code(codigo).message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), body))
                .build()
        }.build()
        val retrofit = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build()
        return HistorialRepository(retrofit.create(ApiService::class.java)) to solicitudes
    }

    // Prepara o comprueba el escenario de prueba para pagina.
    private fun pagina(items: String, cursor: String = "null", cuentas: String = "[]") =
        """{"items":[$items],"next_cursor":$cursor,"accounts":$cuentas}"""

    private companion object {
        const val ID = "1a296ec9-cda3-4441-b1ff-a0377d77d67f"
        const val CUENTA = "abe89500-bfa3-4858-a76c-17e1f607d296"
        const val DIA = "2026-01-10"
        const val cuenta = """{"id":"$CUENTA","name":"Ahorros","currency":"USD"}"""
        const val item = """{"id":"$ID","type":"EXPENSE","occurred_on":"$DIA","amount":"900719925474099.01","account":$cuenta,"category":null,"description":null,"status":"CONFIRMED","can_manage":true}"""
    }
}
