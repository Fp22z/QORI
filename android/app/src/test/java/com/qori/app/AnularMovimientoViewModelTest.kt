package com.qori.app

import com.qori.app.data.model.FiltrosHistorial
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.HistorialRepository
import com.qori.app.viewmodel.HistorialViewModel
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
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.CopyOnWriteArrayList

class AnularMovimientoViewModelTest {

    // Verifica el comportamiento: anula una sola vez y recarga el historial con sus filtros.
    @Test
    fun anulaUnaSolaVezYRecargaElHistorialConSusFiltros() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.editarFiltros(FiltrosHistorial(tipo = "EXPENSE", cuentaId = CUENTA))
        caso.modelo.aplicarFiltros(TOKEN)
        caso.esperar()
        val anterior = caso.modelo.movimientos.single()
        assertTrue(anterior.permiteCambios)

        caso.modelo.anular(TOKEN, ID)
        assertTrue(caso.modelo.anulando)
        caso.modelo.anular(TOKEN, ID)
        caso.esperar()

        assertEquals(listOf("GET", "PATCH", "GET"), caso.solicitudes.map { it.method() })
        assertEquals("/movimientos/$ID/anular", caso.solicitudes[1].url().encodedPath())
        assertEquals(caso.solicitudes.first().url(), caso.solicitudes.last().url())
        val anulado = caso.modelo.movimientos.single()
        assertEquals(anterior.id, anulado.id)
        assertEquals(anterior.amount, anulado.amount)
        assertTrue(anulado.esAnulado)
        assertFalse(anulado.permiteCambios)
        assertEquals("Movimiento anulado.", caso.modelo.avisoAnulacion)
        caso.modelo.anular(TOKEN, ID)
        assertEquals(3, caso.solicitudes.size)
    }

    // Verifica el comportamiento: conserva el movimiento vigente al rechazar por saldo.
    @Test
    fun conservaElMovimientoVigenteAlRechazarPorSaldo() = runBlocking {
        val caso = Escenario(this)
        caso.codigoPatch = 422
        caso.modelo.recargar(TOKEN)
        caso.esperar()
        caso.modelo.anular(TOKEN, ID)
        caso.esperar()

        assertEquals(listOf("GET", "PATCH"), caso.solicitudes.map { it.method() })
        assertTrue(caso.modelo.errorAnulacion.orEmpty().contains("saldo disponible"))
        assertFalse(caso.modelo.movimientos.single().esAnulado)
        assertFalse(caso.modelo.anulando)
    }

    // Verifica el comportamiento: un movimiento no elegible conserva su fila sin envíar cambios.
    @Test
    fun unMovimientoNoElegibleConservaSuFilaSinEnviarCambios() = runBlocking {
        val caso = Escenario(this)
        caso.elegible = false
        caso.modelo.recargar(TOKEN)
        caso.esperar()
        caso.modelo.anular(TOKEN, ID)

        assertFalse(caso.modelo.movimientos.single().permiteCambios)
        assertEquals(listOf("GET"), caso.solicitudes.map { it.method() })
    }

    private class Escenario(private val alcance: CoroutineScope) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        @Volatile var codigoPatch = 204
        @Volatile var elegible = true
        @Volatile var anulada = false

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            val (codigo, datos) = if (solicitud.method() == "PATCH") {
                if (codigoPatch == 204) {
                    anulada = true
                    204 to ""
                } else {
                    codigoPatch to """{"detail":{"code":"SALDO_INSUFICIENTE"}}"""
                }
            } else {
                val estado = if (anulada) "CANCELLED" else "CONFIRMED"
                200 to """{"items":[{"id":"$ID","type":"EXPENSE","occurred_on":"2024-01-01","amount":"45.50",
                    "account":{"id":"$CUENTA","name":"Principal","currency":"PEN"},"category":"Comida",
                    "description":null,"status":"$estado","can_manage":$elegible}],"next_cursor":null,"accounts":[]}"""
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1).code(codigo)
                .message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), datos)).build()
        }.build()
        private val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val modelo = HistorialViewModel(HistorialRepository(api), alcance)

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
        const val CUENTA = "9a719fc8-239f-42de-8fb0-2f28a76d093c"
        const val TOKEN = "Bearer prueba"
    }
}
