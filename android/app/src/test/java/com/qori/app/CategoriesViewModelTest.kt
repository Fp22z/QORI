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
    // Verifica el comportamiento: crea con el tipo seleccionado evita duplicados y recarga.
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

    // Verifica el comportamiento: renombra solo el nombre y rechaza edición del sistema.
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

    // Verifica el comportamiento: archiva con confirmación resuelta y recarga el estado.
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

    // Verifica el comportamiento: PENdiente local y nombre inválido no envían cambios.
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

    // Verifica el comportamiento: muestra conflicto de nombre sin cerrar el formulario.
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

    @Test
    fun restauraArchivadaYRecargaLaListaSinEnviarCambiosParaUnaActiva() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.modelo.restaurar(TOKEN, PROPIA)
        caso.modelo.restaurar(TOKEN, SISTEMA)
        assertEquals(listOf("GET"), caso.solicitudes.map { it.method() })

        caso.modelo.desactivar(TOKEN, PROPIA)
        caso.esperar()
        caso.conflicto = true
        caso.modelo.restaurar(TOKEN, PROPIA)
        caso.esperar()
        assertEquals("ARCHIVED", caso.modelo.categories!!.first { it.id == PROPIA }.status)
        assertTrue(caso.modelo.errorOperacion.orEmpty().contains("ese nombre y tipo"))
        caso.conflicto = false
        caso.modelo.restaurar(TOKEN, PROPIA)
        caso.esperar()
        assertEquals("ACTIVE", caso.modelo.categories!!.first { it.id == PROPIA }.status)
        assertEquals("/categorias/$PROPIA/restaurar", caso.solicitudes[caso.solicitudes.lastIndex - 1].url().encodedPath())
    }

    private class Escenario(
        private val alcance: CoroutineScope,
        tienePendiente: suspend (String) -> Boolean = { false }
    ) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        // Construye la respuesta JSON de una categoría propia activa o archivada.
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
                solicitud.url().encodedPath().endsWith("/restaurar") -> {
                    archivada = false
                    200 to propia()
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

        // Serializa el cuerpo JSON del elemento indicado para la respuesta simulada.
        fun cuerpo(indice: Int) = Buffer().let {
            checkNotNull(solicitudes[indice].body()).writeTo(it)
            JsonParser.parseString(it.readUtf8()).asJsonObject
        }

        // Ejecuta la consulta inicial del escenario y espera a que se estabilice el modelo.
        suspend fun cargar() {
            modelo.cargarCategorias(TOKEN)
            esperar()
        }

        // Espera a que termine el trabajo asíncrono y se publique el estado que comprueba la prueba.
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
