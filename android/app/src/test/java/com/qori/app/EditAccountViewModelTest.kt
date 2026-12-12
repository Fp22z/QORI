package com.qori.app

import com.google.gson.JsonParser
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.AccountsRepository
import com.qori.app.viewmodel.EditAccountViewModel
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
import java.util.concurrent.CopyOnWriteArrayList

class EditAccountViewModelTest {

    // Verifica el comportamiento: carga la cuenta y guarda solo nombre y tipo sin duplicar el envio.
    @Test
    fun cargaLaCuentaYGuardaSoloNombreYTipoSinDuplicarElEnvio() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        assertEquals("Principal", caso.modelo.cuenta?.name)

        caso.modelo.guardar(TOKEN, " Cuenta diaria ", "BANK")
        assertTrue(caso.modelo.guardando)
        caso.modelo.guardar(TOKEN, "Duplicado", "BANK")
        caso.esperar()

        val (get, patch) = caso.solicitudes
        assertEquals(listOf("GET", "PATCH"), caso.solicitudes.map { it.method() })
        assertEquals("/cuentas/$ID", get.url().encodedPath())
        assertEquals(get.url(), patch.url())
        assertEquals(TOKEN, patch.header("Authorization"))

        val buffer = Buffer()
        checkNotNull(patch.body()).writeTo(buffer)
        val datos = JsonParser.parseString(buffer.readUtf8()).asJsonObject
        assertEquals(setOf("name", "type"), datos.keySet())
        assertEquals("Cuenta diaria", datos.get("name").asString)
        assertEquals("BANK", datos.get("type").asString)
        assertEquals("Cuenta diaria", caso.modelo.cuenta?.name)
        assertTrue(caso.modelo.guardado)
        assertFalse(caso.modelo.guardando)
    }

    // Verifica el comportamiento: rechaza nombre vacío o largo y tipo desconocido antes del patch.
    @Test
    fun rechazaNombreVacioOLargoYTipoDesconocidoAntesDelPatch() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        for ((nombre, tipo) in listOf("   " to "CASH", "x".repeat(121) to "BANK", "Cuenta" to "CRYPTO")) {
            caso.modelo.guardar(TOKEN, nombre, tipo)
            assertTrue(caso.modelo.error.orEmpty().isNotBlank())
        }
        assertEquals(listOf("GET"), caso.solicitudes.map { it.method() })
        assertFalse(caso.modelo.guardado)
    }

    // Verifica el comportamiento: el 409 durante el guardado conserva la cuenta y permite reintentar.
    @Test
    fun el409DuranteElGuardadoConservaLaCuentaYPermiteReintentar() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.codigoPatch = 409
        caso.modelo.guardar(TOKEN, "Reserva", "BANK")
        caso.esperar()

        assertEquals("Principal", caso.modelo.cuenta?.name)
        assertTrue(caso.modelo.error.orEmpty().contains("Ya tienes"))
        assertFalse(caso.modelo.guardando)
        assertFalse(caso.modelo.guardado)

        caso.codigoPatch = 200
        caso.modelo.guardar(TOKEN, "Cuenta diaria", "BANK")
        caso.esperar()
        assertTrue(caso.modelo.guardado)
    }

    // Verifica el comportamiento: una cuenta ajena en la respuesta no puede cargarse ni guardarse.
    @Test
    fun unaCuentaAjenaEnLaRespuestaNoPuedeCargarseNiGuardarse() = runBlocking {
        val caso = Escenario(this)
        caso.otroId = true
        caso.cargar()
        caso.modelo.guardar(TOKEN, "Cambio", "BANK")

        assertNull(caso.modelo.cuenta)
        assertTrue(caso.modelo.error.orEmpty().isNotBlank())
        assertEquals(listOf("GET"), caso.solicitudes.map { it.method() })
    }

    private class Escenario(private val alcance: CoroutineScope) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        @Volatile var codigoPatch = 200
        @Volatile var otroId = false

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            val guardando = solicitud.method() == "PATCH"
            val codigo = if (guardando) codigoPatch else 200
            val id = if (otroId) "6a1df74a-10d6-4aa6-a76e-642858474a36" else ID
            val nombre = if (guardando) "Cuenta diaria" else "Principal"
            val tipo = if (guardando) "BANK" else "CASH"
            val cuerpo = """{"id":"$id","name":"$nombre","type":"$tipo","currency":"PEN","opening_on":"2026-01-01"}"""
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1)
                .code(codigo).message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo))
                .build()
        }.build()

        private val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val modelo = EditAccountViewModel(AccountsRepository(api), ID, alcance)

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
        const val TOKEN = "Bearer prueba"
    }
}
