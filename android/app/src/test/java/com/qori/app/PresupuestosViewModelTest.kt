package com.qori.app

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.PresupuestosRepository
import com.qori.app.viewmodel.PresupuestosViewModel
import com.qori.app.viewmodel.desplazarMesPresupuesto
import com.qori.app.viewmodel.nombreMesPresupuesto
import com.qori.app.viewmodel.resumenPresupuesto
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
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.math.BigDecimal
import java.time.YearMonth
import java.util.concurrent.CopyOnWriteArrayList

class PresupuestosViewModelTest {
    @Test
    fun guardaUnPresupuestoEnUsdUnaVezYLoMuestraAlRecargar() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.cargarCategorias(TOKEN)
        caso.esperar()
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "120,25")
        assertTrue(caso.modelo.guardando)
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "5")
        caso.esperar()

        assertEquals(listOf("GET", "POST"), caso.solicitudes.map { it.method() })
        assertEquals("EXPENSE", caso.solicitudes.first().url().queryParameter("tipo"))
        assertEquals("/presupuestos", caso.solicitudes.last().url().encodedPath())
        assertEquals(TOKEN, caso.solicitudes.last().header("Authorization"))
        val cuerpo = checkNotNull(caso.payload)
        assertEquals(setOf("category_id", "month_start", "currency", "amount"), cuerpo.keySet())
        assertEquals("2026-12-01", cuerpo.get("month_start").asString)
        assertEquals("USD", cuerpo.get("currency").asString)
        assertTrue(caso.modelo.guardado)

        caso.modelo.consumirGuardado()
        caso.modelo.cargar(TOKEN)
        caso.esperar()
        val guardado = caso.modelo.presupuestos!!.single()
        assertEquals(BigDecimal("120.25"), guardado.limite)
        assertEquals(CATEGORIA, guardado.categoriaId)
    }

    @Test
    fun rechazaCategoriaImporteMonedaYMesInvalidosAntesDelPost() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.cargarCategorias(TOKEN)
        caso.esperar()
        caso.modelo.guardar(TOKEN, "ajena", "2026-12", "PEN", "20")
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("categoría"))
        for (mes in listOf("2026-13", "2026-12-12", "0000-01")) {
            caso.modelo.guardar(TOKEN, CATEGORIA, mes, "PEN", "20")
            assertTrue(caso.modelo.errorFormulario.orEmpty().contains("mes"))
        }
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "EUR", "20")
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("PEN o USD"))
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "PEN", "0")
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("positivo"))
        assertFalse(caso.solicitudes.any { it.method() == "POST" })
    }

    @Test
    fun duplicadoMuestraMensajeYPermiteCorregirElFormulario() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.cargarCategorias(TOKEN)
        caso.esperar()
        caso.codigoPost = 409
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "PEN", "20")
        caso.esperar()
        assertFalse(caso.modelo.guardado)
        assertFalse(caso.modelo.guardando)
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("categoría, mes y moneda"))

        caso.codigoPost = 201
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "20")
        caso.esperar()
        assertTrue(caso.modelo.guardado)
    }

    @Test
    fun salirSinGuardarSoloConsultaYUnNuevoModeloEmpiezaVacio() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.cargar(TOKEN)
        caso.esperar()
        caso.modelo.cargarCategorias(TOKEN)
        caso.esperar()
        assertEquals(listOf("GET", "GET"), caso.solicitudes.map { it.method() })
        assertNull(caso.payload)
        assertFalse(caso.modelo.guardado)
        assertNull(caso.nuevoModelo().presupuestos)
    }

    @Test
    fun falloDeConexionEnListadoPermiteReintentar() = runBlocking {
        val caso = Escenario(this)
        caso.sinConexion = true
        caso.modelo.cargar(TOKEN)
        caso.esperar()
        assertTrue(caso.modelo.errorLista.orEmpty().contains("conectar"))
        assertNull(caso.modelo.presupuestos)

        caso.sinConexion = false
        caso.modelo.cargar(TOKEN)
        caso.esperar()
        assertNull(caso.modelo.errorLista)
        assertTrue(caso.modelo.presupuestos!!.isEmpty())
    }

    @Test
    fun enviaCuentaPropiaYValidaQueLaMonedaCoincida() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.cargarCategorias(TOKEN)
        caso.modelo.cargarCuentas(TOKEN)
        caso.esperar()
        assertEquals(CUENTA, caso.modelo.cuentas!!.single().id)
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "PEN", "300", CUENTA)
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("moneda"))
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "300", ID)
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("activa"))
        assertFalse(caso.solicitudes.any { it.method() == "POST" })

        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "300", CUENTA)
        caso.esperar()
        assertEquals(CUENTA, caso.payload?.get("account_id")?.asString)
        assertTrue(caso.modelo.guardado)
        caso.modelo.cargar(TOKEN)
        caso.esperar()
        assertEquals("Dólares", caso.modelo.presupuestos!!.single().cuenta)
        assertNull(caso.nuevoModelo().cuentas)
    }

    @Test
    fun ambitoDeCuentaConRespuestaDeOtroAmbitoNoConfirmaGuardado() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.cargarCategorias(TOKEN)
        caso.modelo.cargarCuentas(TOKEN)
        caso.esperar()
        caso.removerCuentaDeRespuesta = true
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "300", CUENTA)
        caso.esperar()
        assertFalse(caso.modelo.guardado)
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("confirmar"))
    }

    @Test
    fun mesCambiaDeAnioYResumenActualizaAmbitoMonedaYSeleccion() {
        val diciembre = YearMonth.of(2026, 12)
        val enero = desplazarMesPresupuesto(diciembre, 1)
        assertEquals("2027-01", enero.toString())
        assertEquals(diciembre, desplazarMesPresupuesto(enero, -1))
        assertEquals("diciembre de 2026", nombreMesPresupuesto(diciembre))
        val minimo = YearMonth.of(1, 1)
        val maximo = YearMonth.of(9999, 12)
        assertEquals(minimo, desplazarMesPresupuesto(minimo, -1))
        assertEquals(maximo, desplazarMesPresupuesto(maximo, 1))
        assertEquals(
            "Límite de S/ 300.00 para Alimentación en diciembre de 2026, aplicado a todas las cuentas de esa moneda.",
            resumenPresupuesto("300", "PEN", "Alimentación", diciembre, false, null)
        )
        assertEquals(
            "Límite de US\$ 31.25 para Transporte en enero de 2027, aplicado a Dólares.",
            resumenPresupuesto("31,25", "USD", "Transporte", enero, true, "Dólares")
        )
        assertTrue(resumenPresupuesto("300", null, "Alimentación", diciembre, true, null).startsWith("Completa"))
    }

    private class Escenario(private val alcance: CoroutineScope) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        @Volatile var payload: JsonObject? = null
        @Volatile var codigoPost = 201
        @Volatile var removerCuentaDeRespuesta = false
        @Volatile var sinConexion = false
        @Volatile private var creado: String? = null

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            if (sinConexion) throw IOException("Fallo simulado")
            val (codigo, cuerpo) = when {
                solicitud.method() == "POST" -> {
                    val salida = Buffer()
                    checkNotNull(solicitud.body()).writeTo(salida)
                    val datos = JsonParser.parseString(salida.readUtf8()).asJsonObject
                    payload = datos
                    if (codigoPost == 201) {
                        val guardado = datos.deepCopy().apply {
                            addProperty("id", ID)
                            addProperty("category_name", "Transporte")
                            addProperty("status", "ACTIVE")
                            if (removerCuentaDeRespuesta) remove("account_id")
                            if (has("account_id")) addProperty("account_name", "Dólares")
                        }.toString()
                        creado = guardado
                        201 to guardado
                    } else {
                        codigoPost to "{}"
                    }
                }
                solicitud.url().encodedPath() == "/categorias" ->
                    200 to """[{"id":"$CATEGORIA","name":"Transporte"}]"""
                solicitud.url().encodedPath() == "/cuentas" ->
                    200 to """[{"id":"$CUENTA","name":"Dólares","currency":"USD"}]"""
                else -> 200 to "[${creado.orEmpty()}]"
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1).code(codigo)
                .message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo)).build()
        }.build()

        private val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        fun nuevoModelo() = PresupuestosViewModel(PresupuestosRepository(api), alcance)
        val modelo = nuevoModelo()
        suspend fun esperar() {
            val trabajos = alcance.coroutineContext.job.children.toList()
            withTimeout(5_000) { trabajos.joinAll() }
        }
    }

    private companion object {
        const val CATEGORIA = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val CUENTA = "a0a0e4b8-a4d9-466b-83f4-fcabf57c766d"
        const val ID = "9a719fc8-239f-42de-8fb0-2f28a76d093c"
        const val TOKEN = "Bearer prueba"
    }
}
