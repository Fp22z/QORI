package com.qori.app

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.qori.app.data.model.PresupuestoResponse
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
    // Verifica el comportamiento: guarda un presupuesto en USD una vez y lo muestra al recargar.
    @Test
    fun guardaUnPresupuestoEnUsdUnaVezYLoMuestraAlRecargar() = runBlocking {
        val caso = Escenario(this)
        caso.modelo.cargarCategorias(TOKEN)
        caso.esperar()
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "120,25")
        assertTrue(caso.modelo.guardando)
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "5")
        caso.esperar()

        assertEquals(listOf("GET", "GET", "POST"), caso.solicitudes.map { it.method() })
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

    // Verifica el comportamiento: rechaza categoría importe moneda y mes inválidos antes del post.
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

    // Verifica el comportamiento: duplicado muestra mensaje y permite corregir el formulario.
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

    // Verifica el comportamiento: salir sin guardar solo consulta y un nuevo modelo empieza vacío.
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

    // Verifica el comportamiento: fallo de conexión en listado permite reintentar.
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

    // Verifica el comportamiento: envía cuenta propia y valida que la moneda coincida.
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

    // Verifica el comportamiento: ambito de cuenta con respuesta de otro ambito no confirma guardado.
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

    // Verifica el comportamiento: mes cambia de año y resumen actualiza ambito moneda y seleccion.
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

    // Verifica el comportamiento: edita solo limite una vez y refresca el presupuesto con la misma identidad.
    @Test
    fun editaSoloLimiteUnaVezYRefrescaElPresupuestoConLaMismaIdentidad() = runBlocking {
        val caso = Escenario(this)
        caso.prepararPresupuesto()
        val original = caso.modelo.presupuestos!!.single()

        caso.modelo.editar(TOKEN, original, "170,50")
        caso.modelo.editar(TOKEN, original, "500")
        caso.esperar()
        assertTrue(caso.modelo.guardado)
        val envios = caso.solicitudes.filter { it.method() == "PATCH" }
        assertEquals(1, envios.size)
        assertEquals("/presupuestos/$ID", envios.single().url().encodedPath())
        val datos = checkNotNull(caso.payload)
        assertEquals(setOf("amount", "previous_amount"), datos.keySet())
        assertEquals("170.50", datos.get("amount").asString)
        assertEquals("120.25", datos.get("previous_amount").asString)

        caso.modelo.consumirGuardado()
        caso.modelo.cargar(TOKEN)
        caso.esperar()
        assertEquals(original.copy(limite = BigDecimal("170.50")), caso.modelo.presupuestos!!.single())
    }

    // Verifica el comportamiento: rechaza limite inválido y reporta conflicto sin confirmar edición.
    @Test
    fun rechazaLimiteInvalidoYReportaConflictoSinConfirmarEdicion() = runBlocking {
        val caso = Escenario(this)
        caso.prepararPresupuesto()
        val original = caso.modelo.presupuestos!!.single()
        caso.modelo.editar(TOKEN, original, "0")
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("positivo"))
        assertFalse(caso.solicitudes.any { it.method() == "PATCH" })

        caso.codigoPatch = 409
        caso.modelo.editar(TOKEN, original, "200")
        caso.esperar()
        assertFalse(caso.modelo.guardado)
        assertFalse(caso.modelo.guardando)
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("cambió"))
        assertEquals(original, caso.modelo.presupuestos!!.single())
    }

    // Verifica el comportamiento: desactiva una vez y recarga el listado con el registro historico.
    @Test
    fun desactivaUnaVezYRecargaElListadoConElRegistroHistorico() = runBlocking {
        val caso = Escenario(this)
        caso.prepararPresupuesto()
        val original = caso.modelo.presupuestos!!.single()
        caso.modelo.desactivar(TOKEN, original)
        caso.modelo.desactivar(TOKEN, original)
        caso.esperar()
        caso.esperar()

        val envios = caso.solicitudes.filter { it.method() == "PATCH" }
        assertEquals(1, envios.size)
        assertEquals("/presupuestos/$ID/desactivar", envios.single().url().encodedPath())
        val desactivado = caso.modelo.presupuestos!!.single()
        assertTrue(caso.modelo.desactivado)
        assertEquals(original.copy(estado = "INACTIVE"), desactivado)
        caso.modelo.consumirDesactivado()
        caso.modelo.editar(TOKEN, desactivado, "200")
        caso.modelo.desactivar(TOKEN, desactivado)
        assertEquals(1, caso.solicitudes.count { it.method() == "PATCH" })
    }

    // Verifica el comportamiento: compara la suma en creacion y reemplaza el importe anterior al editar.
    @Test
    fun comparaLaSumaEnCreacionYReemplazaElImporteAnteriorAlEditar() = runBlocking {
        val caso = Escenario(this)
        val general = presupuesto("400")
        val primera = presupuesto("150", SEGUNDA_CUENTA)
        caso.prepararComparacion(general, primera)

        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "300", CUENTA)
        caso.esperar()
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("US$ 450.00"))
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("US$ 400.00"))

        val cuenta = presupuesto("200", CUENTA)
        caso.prepararComparacion(general, primera, cuenta)
        caso.modelo.editar(TOKEN, cuenta, "250.01")
        caso.esperar()
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("US$ 400.01"))
        assertTrue(caso.solicitudes.all { it.method() == "GET" })

        caso.modelo.editar(TOKEN, cuenta, "250")
        caso.esperar()
        assertTrue(caso.modelo.guardado)
        assertEquals(1, caso.solicitudes.count { it.method() == "PATCH" })
    }

    // Verifica el comportamiento: bloquea crear y editar general por debajo de la suma activa.
    @Test
    fun bloqueaCrearYEditarGeneralPorDebajoDeLaSumaActiva() = runBlocking {
        val caso = Escenario(this)
        val general = presupuesto("500")
        val primera = presupuesto("300", CUENTA)
        val segunda = presupuesto("150", SEGUNDA_CUENTA)
        val inactivo = primera.copy(id = HISTORICO, limite = BigDecimal("900"), estado = "INACTIVE")
        caso.prepararComparacion(primera, segunda, inactivo)

        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "350")
        caso.esperar()
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("Ajusta primero"))
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("US$ 450.00"))
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("US$ 350.00"))
        caso.prepararComparacion(general, primera, segunda, inactivo)
        caso.modelo.editar(TOKEN, general, "449.99")
        caso.esperar()
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("Ajusta primero"))
        assertTrue(caso.solicitudes.all { it.method() == "GET" })

        caso.prepararComparacion(primera, segunda, inactivo)
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "450")
        caso.esperar()
        assertTrue(caso.modelo.guardado)
        assertEquals(1, caso.solicitudes.count { it.method() == "POST" })
    }

    // Verifica el comportamiento: recrea con historico inactivo y conserva el mensaje para duplicado activo.
    @Test
    fun recreaConHistoricoInactivoYConservaElMensajeParaDuplicadoActivo() = runBlocking {
        val caso = Escenario(this)
        val anterior = presupuesto("500", CUENTA).copy(id = HISTORICO, estado = "INACTIVE")
        caso.prepararComparacion(presupuesto("300").copy(id = SEGUNDA_CUENTA), anterior)

        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "250", CUENTA)
        caso.esperar()
        assertTrue(caso.modelo.guardado)
        caso.modelo.consumirGuardado()
        caso.modelo.cargar(TOKEN)
        caso.esperar()
        assertTrue(caso.modelo.presupuestos!!.contains(anterior))
        assertTrue(caso.modelo.presupuestos!!.any { it.id != anterior.id && it.cuentaId == CUENTA && it.estado == "ACTIVE" })

        caso.codigoPost = 409
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "25", CUENTA)
        caso.esperar()
        assertFalse(caso.modelo.guardado)
        assertTrue(caso.modelo.errorFormulario.orEmpty().contains("presupuesto activo"))
    }

    // Verifica el comportamiento: permite especifico sin general activo del mismo ambito.
    @Test
    fun permiteEspecificoSinGeneralActivoDelMismoAmbito() = runBlocking {
        val caso = Escenario(this)
        caso.prepararComparacion(
            presupuesto("100").copy(estado = "INACTIVE"),
            presupuesto("50").copy(moneda = "PEN"),
            presupuesto("50").copy(inicioMes = "2027-01-01"),
            presupuesto("50").copy(categoriaId = SEGUNDA_CUENTA)
        )
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "350", CUENTA)
        caso.esperar()
        assertTrue(caso.modelo.guardado)
        assertNull(caso.modelo.errorFormulario)
    }

    // Verifica el comportamiento: reconsulta conflicto antiguo y permite guardar si se resolvio.
    @Test
    fun reconsultaConflictoAntiguoYPermiteGuardarSiSeResolvio() = runBlocking {
        val caso = Escenario(this)
        caso.prepararComparacion(presupuesto("300"))
        caso.presupuestosRemotos = listOf(presupuesto("400"))
        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "350", CUENTA)
        caso.esperar()
        assertEquals(listOf("GET", "POST"), caso.solicitudes.takeLast(2).map { it.method() })
        assertTrue(caso.modelo.guardado)
    }

    // Verifica el comportamiento: muestra rechazo estructurado del servidor en creacion y edición.
    @Test
    fun muestraRechazoEstructuradoDelServidorEnCreacionYEdicion() = runBlocking {
        val caso = Escenario(this)
        val cuenta = presupuesto("200", CUENTA)
        caso.prepararComparacion(cuenta)
        caso.codigoPost = 422
        caso.codigoPatch = 422
        val mensaje = "En Transporte, los límites por cuenta sumarían US$ 450.00 y el límite general sería de US$ 300.00."
        caso.cuerpoRechazo = """{"detail":{"code":"LIMITE_PRESUPUESTARIO_INCOHERENTE","mensaje":"$mensaje"}}"""

        caso.modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "350", CUENTA)
        caso.esperar()
        assertEquals(mensaje, caso.modelo.errorFormulario)
        caso.modelo.editar(TOKEN, cuenta, "350")
        caso.esperar()
        assertEquals(mensaje, caso.modelo.errorFormulario)
        assertFalse(caso.modelo.guardado)
    }

    // Verifica el comportamiento: separa listados y restaura una sola vez.
    @Test
    fun separaListadosYRestauraUnaSolaVez() = runBlocking {
        val caso = Escenario(this)
        val archivado = presupuesto("150", CUENTA).copy(estado = "INACTIVE")
        val activo = presupuesto("300")
        caso.prepararComparacion(activo, archivado)
        assertEquals(listOf(activo), caso.modelo.presupuestosActivos)
        assertEquals(listOf(archivado), caso.modelo.presupuestosArchivados)

        caso.modelo.restaurar(TOKEN, archivado)
        caso.modelo.restaurar(TOKEN, archivado)
        caso.esperar()
        caso.esperar()
        assertTrue(caso.modelo.restaurado)
        val patch = caso.solicitudes.single { it.method() == "PATCH" }
        assertEquals("/presupuestos/$CUENTA/restaurar", patch.url().encodedPath())
        assertEquals(TOKEN, patch.header("Authorization"))
        assertEquals(listOf(activo, archivado.copy(estado = "ACTIVE")), caso.modelo.presupuestosActivos)
        assertEquals(emptyList<PresupuestoResponse>(), caso.modelo.presupuestosArchivados)
        val nuevaSesion = caso.nuevoModelo()
        assertNull(nuevaSesion.presupuestosActivos)
        assertNull(nuevaSesion.presupuestosArchivados)
        assertFalse(nuevaSesion.restaurado)
    }

    // Verifica el comportamiento: conserva archivado si existe duplicado o supera los limites.
    @Test
    fun conservaArchivadoSiExisteDuplicadoOSuperaLosLimites() = runBlocking {
        val caso = Escenario(this)
        val archivado = presupuesto("150", CUENTA).copy(estado = "INACTIVE")
        caso.prepararComparacion(archivado)

        caso.codigoPatch = 409
        caso.modelo.restaurar(TOKEN, archivado)
        caso.esperar()
        assertTrue(caso.modelo.errorRestauracion.orEmpty().contains("otro presupuesto activo"))
        assertEquals(listOf(archivado), caso.modelo.presupuestosArchivados)

        val mensaje = "La suma supera el límite general."
        caso.codigoPatch = 422
        caso.cuerpoRechazo = """{"detail":{"code":"LIMITE_PRESUPUESTARIO_INCOHERENTE","mensaje":"$mensaje"}}"""
        caso.modelo.restaurar(TOKEN, archivado)
        caso.esperar()
        assertEquals(mensaje, caso.modelo.errorRestauracion)
        assertFalse(caso.modelo.restaurado)
        assertEquals(listOf(archivado), caso.modelo.presupuestosArchivados)
    }

    // Prepara o comprueba el escenario de prueba para presupuesto.
    private fun presupuesto(importe: String, cuenta: String? = null) = PresupuestoResponse(
        if (cuenta == null) ID else cuenta, CATEGORIA, "Transporte", "2026-12-01", "USD",
        BigDecimal(importe), "ACTIVE", cuenta
    )

    private class Escenario(private val alcance: CoroutineScope) {
        val solicitudes = CopyOnWriteArrayList<Request>()
        @Volatile var payload: JsonObject? = null
        @Volatile var codigoPost = 201
        @Volatile var codigoPatch = 204
        @Volatile var cuerpoRechazo = "{}"
        @Volatile var presupuestosRemotos: List<PresupuestoResponse>? = null
        @Volatile var removerCuentaDeRespuesta = false
        @Volatile var sinConexion = false
        @Volatile private var creado: String? = null

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            solicitudes.add(solicitud)
            if (sinConexion) throw IOException("Fallo simulado")
            val (codigo, cuerpo) = when {
                solicitud.method() == "PATCH" && codigoPatch != 204 -> codigoPatch to cuerpoRechazo
                solicitud.method() == "PATCH" -> {
                    val datos = presupuestosRemotos?.firstOrNull {
                        solicitud.url().encodedPath().split('/').contains(it.id)
                    }?.let { Gson().toJsonTree(it).asJsonObject }
                        ?: JsonParser.parseString(checkNotNull(creado)).asJsonObject
                    if (solicitud.url().encodedPath().endsWith("/desactivar")) {
                        datos.addProperty("status", "INACTIVE")
                    } else if (solicitud.url().encodedPath().endsWith("/restaurar")) {
                        datos.addProperty("status", "ACTIVE")
                    } else {
                        val salida = Buffer()
                        checkNotNull(solicitud.body()).writeTo(salida)
                        val cambio = JsonParser.parseString(salida.readUtf8()).asJsonObject
                        payload = cambio
                        datos.addProperty("amount", cambio.get("amount").asString)
                    }
                    presupuestosRemotos = presupuestosRemotos?.map {
                        if (it.id == datos.get("id").asString) Gson().fromJson(datos, PresupuestoResponse::class.java) else it
                    }
                    creado = datos.toString()
                    204 to ""
                }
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
                        presupuestosRemotos = presupuestosRemotos?.plus(Gson().fromJson(guardado, PresupuestoResponse::class.java))
                        creado = guardado
                        201 to guardado
                    } else {
                        codigoPost to cuerpoRechazo
                    }
                }
                solicitud.url().encodedPath() == "/categorias" ->
                    200 to """[{"id":"$CATEGORIA","name":"Transporte"}]"""
                solicitud.url().encodedPath() == "/cuentas" ->
                    200 to """[{"id":"$CUENTA","name":"Dólares","currency":"USD"}]"""
                else -> 200 to (presupuestosRemotos?.let { Gson().toJson(it) } ?: "[${creado.orEmpty()}]")
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1).code(codigo)
                .message("Respuesta simulada")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo)).build()
        }.build()

        private val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        // Crea un modelo nuevo con el repositorio y el alcance de prueba.
        fun nuevoModelo() = PresupuestosViewModel(PresupuestosRepository(api), alcance)
        val modelo = nuevoModelo()
        // Carga los registros indicados para preparar la comparación de límites.
        suspend fun prepararComparacion(vararg registros: PresupuestoResponse) {
            presupuestosRemotos = registros.toList()
            modelo.cargarCategorias(TOKEN)
            modelo.cargarCuentas(TOKEN)
            modelo.cargar(TOKEN)
            esperar()
        }

        // Prepara el presupuesto de prueba y espera a que se cargue.
        suspend fun prepararPresupuesto() {
            modelo.cargarCategorias(TOKEN)
            modelo.cargarCuentas(TOKEN)
            esperar()
            modelo.guardar(TOKEN, CATEGORIA, "2026-12", "USD", "120.25", CUENTA)
            esperar()
            modelo.consumirGuardado()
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
        const val CATEGORIA = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val CUENTA = "a0a0e4b8-a4d9-466b-83f4-fcabf57c766d"
        const val SEGUNDA_CUENTA = "23fda9b0-ed53-4bec-9c02-41c5d5ed2010"
        const val HISTORICO = "7e213c44-bf92-47fe-a1a9-1c02833bda04"
        const val ID = "9a719fc8-239f-42de-8fb0-2f28a76d093c"
        const val TOKEN = "Bearer prueba"
    }
}
