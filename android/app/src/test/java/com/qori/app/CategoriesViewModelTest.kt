package com.qori.app

import com.google.gson.JsonParser
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.CategoriesRepository
import com.qori.app.viewmodel.CategoriesViewModel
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
import java.util.concurrent.CopyOnWriteArrayList

class CategoriesViewModelTest {
    @Test
    fun creaConElTipoSeleccionadoEvitaDuplicadosYRecarga() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.cambiarTipo(TOKEN, "EXPENSE")
        caso.esperar()
        caso.modelo.guardar(TOKEN, "  Nueva  ", id = null)
        caso.modelo.guardar(TOKEN, "Repetida", id = null)
        caso.esperar()

        assertEquals(listOf("GET", "POST", "GET"), caso.solicitudes.map { it.method() })
        assertEquals("EXPENSE", caso.solicitudes.first().url().queryParameter("tipo"))
        assertEquals("/categorias/administracion", caso.solicitudes.first().url().encodedPath())
        assertEquals("Nueva", caso.cuerpo(1).get("name").asString)
        assertEquals("EXPENSE", caso.cuerpo(1).get("type").asString)
        assertTrue(caso.modelo.cerrarFormulario)
    }

    @Test
    fun renombraSoloElNombreYRechazaEdicionDelSistema() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.modelo.guardar(TOKEN, "Cambio", SISTEMA)
        caso.modelo.desactivar(TOKEN, SISTEMA)
        caso.modelo.guardar(TOKEN, "Nuevo nombre", PROPIA)
        caso.esperar()

        assertEquals(listOf("GET", "PATCH", "GET"), caso.solicitudes.map { it.method() })
        assertEquals("/categorias/$PROPIA", caso.solicitudes[1].url().encodedPath())
        assertEquals(setOf("name"), caso.cuerpo(1).keySet())
    }

    @Test
    fun archivaConConfirmacionResueltaYRecargaElEstado() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.modelo.desactivar(TOKEN, PROPIA)
        caso.esperar()

        assertEquals(listOf("GET", "PATCH", "GET"), caso.solicitudes.map { it.method() })
        assertEquals("/categorias/$PROPIA/desactivar", caso.solicitudes[1].url().encodedPath())
        assertEquals("ARCHIVED", caso.modelo.categories?.first { it.id == PROPIA }?.status)
        assertFalse(caso.modelo.categories!!.first { it.id == PROPIA }.esEditable)
        assertEquals("Categoría desactivada.", caso.modelo.aviso)
    }

    @Test
    fun pendienteLocalYNombreInvalidoNoEnvianCambios() = runBlocking {
        val caso = Escenario(this) { it == PROPIA }
        caso.cargar()
        caso.modelo.guardar(TOKEN, "x".repeat(101), id = null)
        assertTrue(caso.modelo.errorOperacion.orEmpty().contains("100"))
        caso.modelo.desactivar(TOKEN, PROPIA)
        caso.esperar()

        assertEquals(listOf("GET"), caso.solicitudes.map { it.method() })
        assertTrue(caso.modelo.errorOperacion.orEmpty().contains("pendiente"))
    }

    @Test
    fun muestraConflictoDeNombreSinCerrarElFormulario() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.conflicto = true
        caso.modelo.guardar(TOKEN, "Repetida", id = null)
        caso.esperar()
        assertTrue(caso.modelo.errorOperacion.orEmpty().contains("ese nombre y tipo"))
        assertFalse(caso.modelo.cerrarFormulario)
        assertFalse(caso.modelo.ocupado)
    }

    private class Escenario(
        private val alcance: CoroutineScope,
        tienePendiente: suspend (String) -> Boolean = { false }
    ) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        @Volatile var conflicto = false
        @Volatile private var archivada = false
        private fun propia() = """{"id":"$PROPIA","name":"Salario","is_system":false,"status":"${if (archivada) "ARCHIVED" else "ACTIVE"}"}"""
        private val sistema = """{"id":"$SISTEMA","name":"Común","is_system":true,"status":"ACTIVE"}"""

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            val (codigo, cuerpo) = when {
                solicitud.method() == "GET" -> 200 to "[${propia()},$sistema]"
                conflicto -> 409 to "{}"
                solicitud.url().encodedPath().endsWith("/desactivar") -> {
                    archivada = true
                    204 to ""
                }
                solicitud.method() == "POST" -> 201 to propia()
                else -> 200 to propia()
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1)
                .code(codigo).message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo)).build()
        }.build()

        private val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val modelo = CategoriesViewModel(CategoriesRepository(api), tienePendiente, alcance)

        fun cuerpo(indice: Int) = Buffer().let {
            checkNotNull(solicitudes[indice].body()).writeTo(it)
            JsonParser.parseString(it.readUtf8()).asJsonObject
        }

        suspend fun cargar() {
            modelo.cargarCategorias(TOKEN)
            esperar()
        }

        suspend fun esperar() {
            withTimeout(5_000) {
                while (true) {
                    val trabajos = alcance.coroutineContext.job.children
                        .filter { it !== coroutineContext.job && it.isActive }.toList()
                    if (trabajos.isEmpty()) break
                    trabajos.joinAll()
                }
            }
        }
    }

    private companion object {
        const val PROPIA = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val SISTEMA = "e499e2a8-7586-4077-9a1d-dce2103203cd"
        const val TOKEN = "Bearer prueba"
    }
}
