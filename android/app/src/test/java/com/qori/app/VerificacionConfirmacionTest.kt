package com.qori.app

import com.google.gson.GsonBuilder
import com.qori.app.data.model.ConfirmacionResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.ConfirmacionPendiente
import com.qori.app.repository.EstadoEnvio
import com.qori.app.repository.ExpenseRepository
import com.qori.app.repository.IncomeRepository
import com.qori.app.viewmodel.verificarPendiente
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class VerificacionConfirmacionTest {

    // Verifica el comportamiento: confirma solo un movimiento registrado y confirmado del tipo solicitado.
    @Test
    fun confirmaSoloUnMovimientoRegistradoYConfirmadoDelTipoSolicitado() = runBlocking {
        for (tipo in tipos) {
            val caso = Escenario(tipo, respuesta = registrado(tipo))
            val resultado = checkNotNull(caso.verificar())

            assertTrue(tipo, resultado.confirmada)
            assertNull(caso.pendiente)
            assertNull(caso.guardada)
            assertEquals(listOf(CONSULTADA), caso.resoluciones)
            caso.comprobarSoloGets(1)
        }
    }

    // Verifica el comportamiento: indeterminado conserva los datos y una consulta manual usa la misma clave.
    @Test
    fun indeterminadoConservaLosDatosYUnaConsultaManualUsaLaMismaClave() = runBlocking {
        for (tipo in tipos) {
            val caso = Escenario(tipo, respuesta = ConfirmacionResponse("INDETERMINADO", null, null, null))

            val resultado = checkNotNull(caso.verificar())
            assertFalse(resultado.confirmada)
            assertTrue(resultado.mensaje.contains("Todavía no se puede confirmar"))
            caso.comprobarPendienteIntacto()
            caso.comprobarSoloGets(1)

            caso.verificar()
            caso.comprobarPendienteIntacto()
            caso.comprobarSoloGets(2)
        }
    }

    // Verifica el comportamiento: PENdiente y cancelado no se tratan como confirmados.
    @Test
    fun pendienteYCanceladoNoSeTratanComoConfirmados() = runBlocking {
        for (tipo in tipos) {
            for ((estado, texto) in listOf("PENDING" to "pendiente", "CANCELLED" to "cancelado")) {
                val caso = Escenario(tipo, respuesta = registrado(tipo).copy(estado = estado))
                val resultado = checkNotNull(caso.verificar())

                assertFalse(resultado.confirmada)
                assertTrue(resultado.mensaje.contains(texto))
                caso.comprobarPendienteIntacto()
                caso.comprobarSoloGets(1)
            }
        }
    }

    // Verifica el comportamiento: rechaza un uuid inválido o una respuesta de otro tipo.
    @Test
    fun rechazaUnUuidInvalidoOUnaRespuestaDeOtroTipo() = runBlocking {
        for (tipo in tipos) {
            val otroTipo = if (tipo == "INCOME") "EXPENSE" else "INCOME"
            val respuestas = listOf(registrado(tipo).copy(id = "1-2-3-4-5"), registrado(otroTipo))
            for (respuesta in respuestas) {
                val caso = Escenario(tipo, respuesta = respuesta)
                val resultado = checkNotNull(caso.verificar())

                assertFalse(resultado.confirmada)
                assertTrue(resultado.mensaje.contains("No se pudo validar"))
                caso.comprobarPendienteIntacto()
                caso.comprobarSoloGets(1)
            }
        }
    }

    // Verifica el comportamiento: HTTP 401 y 500 muestran error y conservan el PENdiente.
    @Test
    fun http401Y500MuestranErrorYConservanElPendiente() = runBlocking {
        for (tipo in tipos) {
            for ((codigo, texto) in listOf(401 to "Tu sesión expiró", 500 to "No se pudo verificar")) {
                val caso = Escenario(tipo, codigo = codigo)
                val resultado = checkNotNull(caso.verificar())

                assertFalse(resultado.confirmada)
                assertTrue(resultado.mensaje.contains(texto))
                caso.comprobarPendienteIntacto()
                caso.comprobarSoloGets(1)
            }
        }
    }

    // Verifica el comportamiento: pérdida de conexión conserva el request id y solo intenta el get.
    @Test
    fun perdidaDeConexionConservaElRequestIdYSoloIntentaElGet() = runBlocking {
        for (tipo in tipos) {
            val caso = Escenario(tipo, sinConexion = true)
            val resultado = checkNotNull(caso.verificar())

            assertFalse(resultado.confirmada)
            assertTrue(resultado.mensaje.contains("No hay conexión"))
            caso.comprobarPendienteIntacto()
            caso.comprobarSoloGets(1)
        }
    }

    // Verifica el comportamiento: respuesta tardia no resuelve ni publica resultados para otro PENdiente.
    @Test
    fun respuestaTardiaNoResuelveNiPublicaResultadosParaOtroPendiente() = runBlocking {
        for (tipo in tipos) {
            val caso = Escenario(tipo, respuesta = registrado(tipo))
            val respuestaLista = CompletableDeferred<Unit>()
            val entregarRespuesta = CompletableDeferred<Unit>()
            val otroPendiente = caso.original.copy(requestId = OTRA_CONFIRMACION)

            withTimeout(5_000) {
                val consulta = async {
                    caso.verificar {
                        respuestaLista.complete(Unit)
                        entregarRespuesta.await()
                    }
                }
                respuestaLista.await()
                caso.pendiente = otroPendiente
                caso.guardada = otroPendiente
                entregarRespuesta.complete(Unit)
                assertNull(consulta.await())
            }

            assertEquals(otroPendiente, caso.pendiente)
            assertEquals(otroPendiente, caso.guardada)
            assertTrue(caso.resoluciones.isEmpty())
            caso.comprobarSoloGets(1)
        }
    }

    private class Escenario(
        private val tipo: String,
        codigo: Int = 200,
        respuesta: ConfirmacionResponse? = null,
        sinConexion: Boolean = false
    ) {
        val original = ConfirmacionPendiente(
            "cuenta-prueba", "categoria-prueba", "2026-01-01", "15.25",
            CONSULTADA, EstadoEnvio.REINTENTO
        )
        var pendiente: ConfirmacionPendiente? = original
        var guardada: ConfirmacionPendiente? = original
        val resoluciones = mutableListOf<String>()
        private val solicitudes = CopyOnWriteArrayList<Request>()
        private val gson = GsonBuilder().serializeNulls().create()
        private val cliente = OkHttpClient.Builder()
            .addInterceptor { cadena ->
                val solicitud = cadena.request()
                solicitudes.add(solicitud)
                if (sinConexion) throw IOException("Desconexión simulada")

                // La respuesta se fabrica antes de que OkHttp abra una conexión.
                okhttp3.Response.Builder()
                    .request(solicitud)
                    .protocol(Protocol.HTTP_1_1)
                    .code(codigo)
                    .message("Respuesta de prueba")
                    .body(ResponseBody.create(
                        MediaType.parse("application/json"),
                        respuesta?.let { gson.toJson(it) } ?: "{}"
                    ))
                    .build()
            }
            .build()
        private val api = Retrofit.Builder()
            .baseUrl("https://qori.invalid/")
            .client(cliente)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
        private val consultar: suspend (String, String) -> Response<ConfirmacionResponse> =
            if (tipo == "INCOME") IncomeRepository(api)::verificarConfirmacion
            else ExpenseRepository(api)::verificarConfirmacion

        // Consulta la confirmación y espera la respuesta controlada por la prueba.
        suspend fun verificar(antesDeEntregar: suspend () -> Unit = {}) =
            verificarPendiente(
                requestId = checkNotNull(pendiente).requestId,
                tipoEsperado = tipo,
                consultar = { id ->
                    val respuesta = consultar("Bearer sesion-simulada", id)
                    antesDeEntregar()
                    respuesta
                },
                sigueVigente = { pendiente?.requestId == it },
                resolver = { id ->
                    resoluciones.add(id)
                    if (guardada?.requestId == id) {
                        guardada = null
                        true
                    } else {
                        false
                    }
                }
            ).also { if (it?.confirmada == true) pendiente = null }

        // Comprueba que la solicitud pendiente conserva todos sus datos.
        fun comprobarPendienteIntacto() {
            assertEquals(original, pendiente)
            assertEquals(original, guardada)
            assertTrue(resoluciones.isEmpty())
        }

        // Comprueba que la cantidad de consultas GET coincide con la esperada.
        fun comprobarSoloGets(cantidad: Int) {
            assertEquals(cantidad, solicitudes.size)
            for (solicitud in solicitudes) {
                assertEquals("GET", solicitud.method())
                assertEquals("/movimientos/confirmaciones/$CONSULTADA", solicitud.url().encodedPath())
                assertEquals("Bearer sesion-simulada", solicitud.header("Authorization"))
                assertNull(solicitud.body())
            }
        }
    }

    private companion object {
        val tipos = listOf("INCOME", "EXPENSE")
        const val CONSULTADA = "00000000-0000-4000-8000-000000000001"
        const val OTRA_CONFIRMACION = "00000000-0000-4000-8000-000000000002"
        const val MOVIMIENTO = "00000000-0000-4000-8000-000000000003"

        // Crea una respuesta de confirmación registrada para el tipo de movimiento indicado.
        fun registrado(tipo: String) = ConfirmacionResponse("REGISTRADO", MOVIMIENTO, "CONFIRMED", tipo)
    }
}
