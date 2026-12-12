package com.qori.app

import com.qori.app.data.remote.ApiService
import com.qori.app.repository.AccountsRepository
import com.qori.app.viewmodel.AccountsViewModel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class DesactivarCuentaViewModelTest {
    // Verifica el comportamiento: envía un solo patch y recarga tras la respuesta 204.
    @Test
    fun enviaUnSoloPatchYRecargaTrasLaRespuesta204() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()

        caso.modelo.desactivarCuenta(TOKEN, ID)
        assertTrue(caso.modelo.desactivando)
        caso.modelo.desactivarCuenta(TOKEN, ID)
        caso.esperar()

        assertEquals(listOf("GET", "PATCH", "GET"), caso.solicitudes.map { it.method() })
        val patch = caso.solicitudes[1]
        assertEquals("/cuentas/$ID/desactivar", patch.url().encodedPath())
        assertEquals(TOKEN, patch.header("Authorization"))
        assertTrue(caso.modelo.accounts.orEmpty().isEmpty())
        assertNotNull(caso.modelo.avisoDesactivacion)
        assertFalse(caso.modelo.desactivando)
    }

    // Verifica el comportamiento: una confirmación local bloquea la desactivación antes del patch.
    @Test
    fun unaConfirmacionLocalBloqueaLaDesactivacionAntesDelPatch() = runBlocking {
        val caso = Escenario(this) { cuentaId -> cuentaId == ID }
        caso.cargar()
        caso.modelo.desactivarCuenta(TOKEN, ID)
        caso.esperar()

        assertEquals(listOf("GET"), caso.solicitudes.map { it.method() })
        assertTrue(caso.modelo.errorDesactivacion.orEmpty().contains("confirmación pendiente"))
        assertEquals(ID, caso.modelo.accounts?.single()?.id)
    }

    // Verifica el comportamiento: un fallo de lectura local bloquea el patch.
    @Test
    fun unFalloDeLecturaLocalBloqueaElPatch() = runBlocking {
        val caso = Escenario(this) { throw IOException("Lectura simulada") }
        caso.cargar()
        caso.modelo.desactivarCuenta(TOKEN, ID)
        caso.esperar()

        assertEquals(1, caso.solicitudes.size)
        assertTrue(caso.modelo.errorDesactivacion.orEmpty().contains("comprobar"))
        assertFalse(caso.modelo.desactivando)
    }

    // Verifica el comportamiento: muestra el motivo del 409 y conserva la cuenta.
    @Test
    fun muestraElMotivoDel409YConservaLaCuenta() = runBlocking {
        val caso = Escenario(this)
        caso.cargar()
        caso.codigo = 409
        caso.modelo.desactivarCuenta(TOKEN, ID)
        caso.esperar()

        assertEquals(listOf("GET", "PATCH"), caso.solicitudes.map { it.method() })
        assertTrue(caso.modelo.errorDesactivacion.orEmpty().contains("saldo registrado"))
        assertEquals(ID, caso.modelo.accounts?.single()?.id)
        assertNull(caso.modelo.avisoDesactivacion)
    }

    private class Escenario(
        private val alcance: CoroutineScope,
        tienePendiente: suspend (String) -> Boolean = { false }
    ) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        @Volatile var codigo = 204
        private var archivada = false

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            val (estado, cuerpo) = if (solicitud.method() == "PATCH") {
                if (codigo == 204) {
                    archivada = true
                    204 to ""
                } else {
                    codigo to """{"detail":{"code":"CUENTA_CON_SALDO"}}"""
                }
            } else {
                200 to if (archivada) "[]" else """[{"id":"$ID","name":"Principal","currency":"PEN","opening_on":"2026-01-01","available_balance":"0.00","reserved_balance":"0.00"}]"""
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1)
                .code(estado).message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo))
                .build()
        }.build()

        private val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val modelo = AccountsViewModel(AccountsRepository(api), tienePendiente, alcance)

        // Ejecuta la consulta inicial del escenario y espera a que se estabilice el modelo.
        suspend fun cargar() {
            modelo.cargarCuentas(TOKEN)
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
        const val ID = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val TOKEN = "Bearer prueba"
    }
}
