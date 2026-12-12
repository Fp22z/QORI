package com.qori.app

import com.google.gson.JsonParser
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.MovementCorrectionRepository
import com.qori.app.viewmodel.MovementCorrectionViewModel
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
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList

class MovementCorrectionViewModelTest {

    // Verifica el comportamiento: cargar y salir sin guardar solo consulta.
    @Test
    fun cargarYSalirSinGuardarSoloConsulta() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()

        assertEquals(listOf("GET", "GET"), caso.solicitudes.map { it.method() })
        assertEquals("INCOME", caso.solicitudes.last().url().queryParameter("tipo"))
        assertEquals("45.50", caso.modelo.movimiento?.amount?.toPlainString())
        assertFalse(caso.modelo.guardado)
    }

    // Verifica el comportamiento: guarda con revision sin cuenta ni tipo y ejecuta un solo patch.
    @Test
    fun guardaConRevisionSinCuentaNiTipoYEjecutaUnSoloPatch() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.modelo.guardar(TOKEN, "35,25", DIA, CATEGORIA)
        caso.modelo.guardar(TOKEN, "20", DIA, CATEGORIA)
        caso.esperar()

        val patch = caso.solicitudes.single { it.method() == "PATCH" }
        val buffer = Buffer()
        checkNotNull(patch.body()).writeTo(buffer)
        val datos = JsonParser.parseString(buffer.readUtf8()).asJsonObject
        assertEquals(setOf("revision", "amount", "category_id", "occurred_on"), datos.keySet())
        assertEquals(REVISION, datos.get("revision").asString)
        assertEquals("35.25", datos.get("amount").asString)
        assertEquals(ID, caso.modelo.movimiento?.id)
        assertTrue(caso.modelo.guardado)
    }

    // Verifica el comportamiento: rechaza importe fecha y categoría inválidos antes del patch.
    @Test
    fun rechazaImporteFechaYCategoriaInvalidosAntesDelPatch() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.modelo.guardar(TOKEN, "0", DIA, CATEGORIA)
        assertTrue(caso.modelo.error.orEmpty().contains("importe"))
        caso.modelo.guardar(TOKEN, "2", DIA.minusYears(9), CATEGORIA)
        assertTrue(caso.modelo.error.orEmpty().contains("fecha"))
        caso.modelo.guardar(TOKEN, "2", DIA, "otra-categoria")
        assertTrue(caso.modelo.error.orEmpty().contains("categoría"))
        assertFalse(caso.solicitudes.any { it.method() == "PATCH" })
    }

    // Verifica el comportamiento: muestra saldo insuficiente y conflicto sin marcar guardado.
    @Test
    fun muestraSaldoInsuficienteYConflictoSinMarcarGuardado() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.codigoPatch = 422
        caso.modelo.guardar(TOKEN, "40", DIA, CATEGORIA)
        caso.esperar()
        assertTrue(caso.modelo.error.orEmpty().contains("saldo disponible"))
        assertFalse(caso.modelo.guardado)
        caso.codigoPatch = 409
        caso.modelo.guardar(TOKEN, "40", DIA, CATEGORIA)
        caso.esperar()
        assertTrue(caso.modelo.error.orEmpty().contains("Vuelve a cargar"))
        assertFalse(caso.modelo.guardado)
    }

    private class Escenario(private val alcance: CoroutineScope) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        @Volatile var codigoPatch = 200

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            val (codigo, datos) = when {
                solicitud.method() == "PATCH" -> codigoPatch to when (codigoPatch) {
                    409 -> """{"detail":"El movimiento cambió. Vuelve a cargarlo antes de guardar."}"""
                    422 -> """{"detail":{"code":"SALDO_INSUFICIENTE"}}"""
                    else -> """{"id":"$ID"}"""
                }
                solicitud.url().encodedPath() == "/categorias" -> 200 to """[{"id":"$CATEGORIA","name":"Sueldo"}]"""
                else -> 200 to """{"id":"$ID","type":"INCOME",
                    "account":{"id":"cuenta","name":"Principal","currency":"PEN"},"opening_on":"2020-01-01",
                    "category_id":"$CATEGORIA","category":"Sueldo","occurred_on":"$DIA","amount":"45.50","revision":"$REVISION"}"""
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1).code(codigo)
                .message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), datos)).build()
        }.build()
        private val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val modelo = MovementCorrectionViewModel(MovementCorrectionRepository(api), ID, alcance)

        // Ejecuta la consulta inicial del escenario y espera a que se estabilice el modelo.
        suspend fun cargar() {
            modelo.cargar(TOKEN)
            esperar()
        }

        // Espera a que termine el trabajo asíncrono y se publique el estado que comprueba la prueba.
        suspend fun esperar() {
            val trabajos = alcance.coroutineContext.job.children.toList()
            withTimeout(5_000) { trabajos.joinAll() }
        }
    }

    private companion object {
        const val ID = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val CATEGORIA = "4a7d923a-3eb5-41ca-904b-e61307da65cf"
        const val TOKEN = "Bearer prueba"
        val REVISION = "a".repeat(64)
        val DIA: LocalDate = LocalDate.of(2024, 1, 1)
    }
}
