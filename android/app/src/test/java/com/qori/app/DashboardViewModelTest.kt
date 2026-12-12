package com.qori.app

import com.qori.app.data.model.RangoIndicadores
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.IndicadoresRepository
import com.qori.app.viewmodel.DashboardViewModel
import com.qori.app.viewmodel.PeriodoDashboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList

class DashboardViewModelTest {
    // Verifica el comportamiento: consulta mes actual y anterior incluso con cambio de año.
    @Test
    fun consultaMesActualYAnteriorInclusoConCambioDeAnio() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.actualizar(TOKEN)
        assertTrue(caso.modelo.cargando)
        caso.esperar()
        assertEquals("2026-01-01", caso.solicitudes.last().url().queryParameter("desde"))
        assertEquals("2026-01-31", caso.solicitudes.last().url().queryParameter("hasta"))

        caso.modelo.seleccionar(TOKEN, PeriodoDashboard.MES_ANTERIOR)
        caso.esperar()
        val anterior = caso.solicitudes.last()
        assertEquals("GET", anterior.method())
        assertEquals("/indicadores", anterior.url().encodedPath())
        assertEquals("2025-12-01", anterior.url().queryParameter("desde"))
        assertEquals("2025-12-31", anterior.url().queryParameter("hasta"))
        assertEquals(TOKEN, anterior.header("Authorization"))
        assertFalse(caso.modelo.cargando)
    }

    // Verifica el comportamiento: rechaza rango invertido y recarga el ultimo rango aplicado.
    @Test
    fun rechazaRangoInvertidoYRecargaElUltimoRangoAplicado() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.seleccionar(TOKEN, PeriodoDashboard.PERSONALIZADO)
        caso.modelo.editarRango(RangoIndicadores(LocalDate.parse("2025-07-09"), LocalDate.parse("2025-07-01")))
        caso.modelo.aplicarRango(TOKEN)
        assertTrue(caso.modelo.errorFechas.orEmpty().contains("inicial"))
        assertTrue(caso.solicitudes.isEmpty())

        val fecha = LocalDate.parse("2025-07-09")
        caso.modelo.editarRango(RangoIndicadores(fecha, fecha))
        caso.modelo.aplicarRango(TOKEN)
        caso.esperar()
        caso.contenido = "[]"
        caso.modelo.editarRango(RangoIndicadores(fecha, fecha.plusDays(1)))
        caso.modelo.actualizar(TOKEN)
        caso.esperar()
        assertEquals(caso.solicitudes.first().url(), caso.solicitudes.last().url())
        assertEquals(RangoIndicadores(fecha, fecha), caso.modelo.rangoConsultado)
        assertTrue(caso.modelo.indicadores!!.isEmpty())
    }

    // Verifica el comportamiento: conserva exactitud y separa los indicadores por moneda.
    @Test
    fun conservaExactitudYSeparaLosIndicadoresPorMoneda() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.actualizar(TOKEN)
        caso.esperar()
        val monedas = caso.modelo.indicadores!!.associateBy { it.moneda }
        assertEquals(setOf("PEN", "USD"), monedas.keys)
        assertEquals(BigDecimal("900719925474099.01"), monedas.getValue("PEN").balance)
        assertEquals(BigDecimal("-5.25"), monedas.getValue("USD").balance)
    }

    // Verifica el comportamiento: muestra error de conexión y permite reintentar sin mostrar datos antiguos.
    @Test
    fun muestraErrorDeConexionYPermiteReintentarSinMostrarDatosAntiguos() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.actualizar(TOKEN)
        caso.esperar()
        caso.sinConexion = true
        caso.modelo.actualizar(TOKEN)
        caso.esperar()
        assertTrue(caso.modelo.error.orEmpty().contains("conexión"))
        assertNull(caso.modelo.indicadores)

        caso.sinConexion = false
        caso.contenido = "[]"
        caso.modelo.actualizar(TOKEN)
        caso.esperar()
        assertNull(caso.modelo.error)
        assertTrue(caso.modelo.indicadores!!.isEmpty())
    }

    // Verifica el comportamiento: error 401 limpia los indicadores y sesión nueva empieza vacía.
    @Test
    fun error401LimpiaLosIndicadoresYSesionNuevaEmpiezaVacia() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.actualizar(TOKEN)
        caso.esperar()
        assertTrue(caso.modelo.indicadores!!.isNotEmpty())
        assertNull(caso.nuevoModelo().indicadores)
        caso.codigo = 401
        caso.modelo.actualizar(TOKEN)
        caso.esperar()
        assertTrue(caso.modelo.error.orEmpty().contains("sesión expiró"))
        assertNull(caso.modelo.indicadores)
    }

    private class Escenario(private val alcance: CoroutineScope) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        @Volatile var sinConexion = false
        @Volatile var codigo = 200
        @Volatile var contenido = """[
            {"moneda":"PEN","ingresos":"900719925474100.01","gastos":"1.00","balance":"900719925474099.01","movimientos":2},
            {"moneda":"USD","ingresos":"0.00","gastos":"5.25","balance":"-5.25","movimientos":1}
        ]"""
        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            if (sinConexion) throw IOException("Desconexión simulada")
            val desde = solicitud.url().queryParameter("desde")
            val hasta = solicitud.url().queryParameter("hasta")
            val cuerpo = """{"desde":"$desde","hasta":"$hasta","indicadores":$contenido}"""
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1).code(codigo)
                .message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo)).build()
        }.build()
        private val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val modelo = nuevoModelo()

        // Crea un modelo nuevo con el repositorio y el alcance de prueba.
        fun nuevoModelo() = DashboardViewModel(IndicadoresRepository(api), { LocalDate.of(2026, 1, 18) }, alcance)
        // Espera a que termine el trabajo asíncrono y se publique el estado que comprueba la prueba.
        suspend fun esperar() {
            val trabajos = alcance.coroutineContext.job.children.toList()
            withTimeout(5_000) { trabajos.joinAll() }
        }
    }

    private companion object {
        const val TOKEN = "Bearer prueba"
    }
}
