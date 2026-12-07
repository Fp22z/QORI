package com.qori.app

import com.google.gson.Gson
import com.qori.app.data.model.FiltrosHistorial
import com.qori.app.data.model.TransferRequest
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.HistorialRepository
import com.qori.app.repository.TransferPendingStore
import com.qori.app.repository.TransferRepository
import com.qori.app.viewmodel.TransferViewModel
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
import java.util.concurrent.CopyOnWriteArrayList

class TransferViewModelTest {
    @Test
    fun perdidaDeRespuestaSeRecuperaPorGetSinReenviarYSinCruzarSesiones() = runBlocking {
        val red = Escenario(this)
        val almacenA = Almacen()
        val primerModelo = red.modelo(almacenA)
        primerModelo.cargar(TOKEN)
        red.esperar()
        red.perderRespuesta = true
        primerModelo.transferir(TOKEN, ORIGEN, DESTINO, "10,25", "Ahorro")
        red.esperar()
        val pendiente = checkNotNull(almacenA.guardada)
        assertEquals("10.25", pendiente.amount)
        assertEquals(pendiente, red.enviadas.single())

        val modeloB = red.modelo(Almacen())
        modeloB.cargar("Bearer otra-prueba")
        red.esperar()
        assertNull(modeloB.pendiente)
        val regresoA = red.modelo(almacenA)
        regresoA.cargar(TOKEN)
        red.esperar()
        assertEquals(pendiente, regresoA.pendiente)
        regresoA.transferir(TOKEN, ORIGEN, DESTINO, "14", "Nueva")
        regresoA.verificar(TOKEN)
        red.esperar()
        assertEquals(1, red.enviadas.size)
        assertTrue(red.solicitudes.last().url().encodedPath().endsWith(pendiente.requestId))
        assertTrue(regresoA.guardado)
        assertNull(almacenA.guardada)
    }

    @Test
    fun reintentoUsaSolicitudOriginalYBloqueaPulsaciones() = runBlocking {
        val red = Escenario(this)
        val almacen = Almacen()
        val modelo = red.modelo(almacen)
        modelo.cargar(TOKEN)
        red.esperar()
        red.perderRespuesta = true
        modelo.transferir(TOKEN, ORIGEN, DESTINO, "10", "")
        modelo.transferir(TOKEN, ORIGEN, DESTINO, "20", "")
        red.esperar()
        assertEquals(1, red.enviadas.size)
        red.perderRespuesta = false
        modelo.reintentar(TOKEN)
        red.esperar()
        assertEquals(2, red.enviadas.size)
        assertEquals(red.enviadas[0], red.enviadas[1])
        assertTrue(modelo.guardado)
    }

    @Test
    fun rechazoDefinitivoInicialLiberaElBorradorParaUnaNuevaOperacion() = runBlocking {
        val red = Escenario(this)
        val almacen = Almacen()
        val modelo = red.modelo(almacen)
        modelo.cargar(TOKEN)
        red.esperar()
        red.codigo = 422
        modelo.transferir(TOKEN, ORIGEN, DESTINO, "10", "")
        red.esperar()
        assertNull(modelo.pendiente)
        assertNull(almacen.guardada)
        assertTrue(modelo.error.orEmpty().contains("saldo"))
        red.codigo = 201
        modelo.transferir(TOKEN, ORIGEN, DESTINO, "8", "")
        red.esperar()
        assertFalse(red.enviadas[0].requestId == red.enviadas[1].requestId)
    }

    @Test
    fun consultarYSalirNoCreaPendienteYValidaMonedaCuentasEImporte() = runBlocking {
        val red = Escenario(this)
        val almacen = Almacen()
        val modelo = red.modelo(almacen)
        modelo.cargar(TOKEN)
        red.esperar()
        assertEquals(listOf("GET"), red.solicitudes.map { it.method() })
        assertNull(almacen.guardada)
        modelo.transferir(TOKEN, ORIGEN, ORIGEN, "10", "")
        assertTrue(modelo.error.orEmpty().contains("distintas"))
        modelo.transferir(TOKEN, ORIGEN, DOLARES, "10", "")
        assertTrue(modelo.error.orEmpty().contains("moneda"))
        modelo.transferir(TOKEN, ORIGEN, DESTINO, "0", "")
        assertTrue(modelo.error.orEmpty().contains("positivo"))
        assertTrue(red.enviadas.isEmpty())
    }

    @Test
    fun historialDeTransferenciasConservaOrigenDestinoYNoOfreceEdicion() = runBlocking {
        val red = Escenario(this)
        val historial = HistorialRepository(red.api)
        val pagina = historial.consultar(TOKEN, FiltrosHistorial(tipo = "TRANSFER", cuentaId = DESTINO))
        val movimiento = pagina.movimientos.single()
        assertEquals("/movimientos/transferencias", red.solicitudes.single().url().encodedPath())
        assertEquals(DESTINO, red.solicitudes.single().url().queryParameter("cuenta_id"))
        assertEquals(ORIGEN, movimiento.account.id)
        assertEquals(DESTINO, movimiento.toAccount?.id)
        assertFalse(movimiento.permiteCambios)
    }

    private class Almacen : TransferPendingStore {
        var guardada: TransferRequest? = null
        override suspend fun leer() = guardada
        override suspend fun preparar(solicitud: TransferRequest): Pair<TransferRequest, Boolean> {
            val anterior = guardada
            if (anterior != null) return anterior to false
            guardada = solicitud
            return solicitud to true
        }
        override suspend fun resolver(requestId: String): Boolean {
            if (guardada?.requestId != requestId) return false
            guardada = null
            return true
        }
    }

    private class Escenario(private val alcance: CoroutineScope) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        val enviadas = CopyOnWriteArrayList<TransferRequest>()
        @Volatile var perderRespuesta = false
        @Volatile var codigo = 201

        private fun cuenta(id: String, moneda: String) = """{"id":"$id","name":"Cuenta","currency":"$moneda",
            "opening_on":"2020-01-01","available_balance":"50.00","reserved_balance":"0.00"}"""

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            val ruta = solicitud.url().encodedPath()
            val (estado, datos) = when {
                solicitud.method() == "POST" -> {
                    val salida = Buffer()
                    checkNotNull(solicitud.body()).writeTo(salida)
                    enviadas.add(Gson().fromJson(salida.readUtf8(), TransferRequest::class.java))
                    if (perderRespuesta) throw IOException("Respuesta perdida")
                    codigo to if (codigo == 422) """{"detail":{"code":"TRANSFERENCIA_RECHAZADA","mensaje":"No hay saldo."}}"""
                        else """{"id":"$ID"}"""
                }
                ruta.startsWith("/movimientos/transferencias/confirmaciones/") ->
                    200 to """{"resultado":"REGISTRADO","id":"$ID","estado":"CONFIRMED"}"""
                ruta == "/movimientos/transferencias" -> 200 to
                    """{"items":[{"id":"$ID","type":"TRANSFER","occurred_on":"2024-01-01","amount":"10.00","status":"CONFIRMED",
                    "account":${cuenta(ORIGEN, "PEN")},"to_account":${cuenta(DESTINO,"PEN")},"can_manage":false}],
                    "next_cursor":null,"accounts":[]}"""
                else -> 200 to "[${cuenta(ORIGEN,"PEN")},${cuenta(DESTINO,"PEN")},${cuenta(DOLARES,"USD")}]"
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1).code(estado)
                .message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), datos)).build()
        }.build()

        val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        fun modelo(almacen: Almacen) = TransferViewModel(TransferRepository(api), almacen, alcance)
        suspend fun esperar() {
            val trabajos = alcance.coroutineContext.job.children.toList()
            withTimeout(5_000) { trabajos.joinAll() }
        }
    }

    private companion object {
        const val ORIGEN = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val DESTINO = "9a719fc8-239f-42de-8fb0-2f28a76d093c"
        const val DOLARES = "9a719fc8-239f-42de-8fb0-2f28a76d093d"
        const val ID = "9a719fc8-239f-42de-8fb0-2f28a76d093e"
        const val TOKEN = "Bearer prueba"
    }
}
