package com.qori.app

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.qori.app.data.model.PresupuestoResponse
import com.qori.app.data.remote.ApiService
import com.qori.app.navigation.ContextoLocalizadoQori
import com.qori.app.repository.PresupuestosRepository
import com.qori.app.ui.screens.CrearPresupuestoScreen
import com.qori.app.ui.screens.PresupuestosScreen
import com.qori.app.viewmodel.PresupuestosViewModel
import com.qori.app.viewmodel.nombreMesPresupuesto
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.math.BigDecimal
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class PresupuestosScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val vuelven = AtomicInteger()
    private val guardados = AtomicInteger()
    private val posts = AtomicInteger()
    private val patches = AtomicInteger()

    // Verifica el comportamiento: selecciona cuenta y cambia mes en el resumen antes de guardar.
    @Test
    fun seleccionaCuentaYCambiaMesEnElResumenAntesDeGuardar() {
        val mes = YearMonth.now(ZoneId.of("America/Lima"))
        mostrar()
        esperarHabilitado("Seleccionar categoría")
        compose.onNodeWithText("Seleccionar categoría").performScrollTo().performClick()
        compose.onNodeWithText("Alimentación").performClick()
        compose.onNodeWithText("Una cuenta específica").performScrollTo().performClick()
        esperarHabilitado("Seleccionar cuenta")
        compose.onNodeWithText("Seleccionar cuenta").performScrollTo().performClick()
        compose.onNodeWithText("Dólares · USD").performClick()
        compose.onNodeWithText("USD").assertIsSelected().assertIsNotEnabled()
        compose.onNodeWithText("PEN").assertIsNotEnabled()

        compose.onNodeWithContentDescription("Importe máximo").performScrollTo().performTextInput("300")
        compose.onNodeWithContentDescription("Mes siguiente").performScrollTo().performClick()
        val siguiente = nombreMesPresupuesto(mes.plusMonths(1))
        compose.onNodeWithText(siguiente.replaceFirstChar { it.titlecase() }).assertExists()
        compose.onNodeWithText("Límite de US\$ 300.00 para Alimentación en $siguiente, aplicado a Dólares.")
            .performScrollTo().assertExists()
        compose.onNodeWithContentDescription("Mes anterior").performScrollTo().performClick()
        compose.onNodeWithText(nombreMesPresupuesto(mes).replaceFirstChar { it.titlecase() }).assertExists()

        compose.onNodeWithText("Guardar").performScrollTo().performClick()
        compose.waitUntil(5_000) { guardados.get() == 1 }
        assertEquals(1, posts.get())
    }

    // Verifica el comportamiento: cancelar y atrás vuelven sin envíar presupuesto.
    @Test
    fun cancelarYAtrasVuelvenSinEnviarPresupuesto() {
        mostrar()
        compose.onNodeWithText("Cancelar").performScrollTo().performClick()
        pressBack()
        compose.waitUntil(5_000) { vuelven.get() == 2 }
        assertEquals(0, posts.get())
    }

    // Verifica el comportamiento: editar muestra datos fijos y cancelar o atrás no guardan.
    @Test
    fun editarMuestraDatosFijosYCancelarOAtrasNoGuardan() {
        mostrar(presupuesto = PresupuestoResponse(
            ID, CATEGORIA, "Alimentación", "2026-12-01", "USD",
            BigDecimal("120.25"), "ACTIVE", CUENTA, "Dólares"
        ))
        compose.onNodeWithText("Editar presupuesto").assertExists()
        compose.onNodeWithText("Categoría: Alimentación").assertExists()
        compose.onNodeWithText("Ámbito: Cuenta: Dólares").assertExists()
        compose.onNodeWithText("Mes: diciembre de 2026").assertExists()
        compose.onNodeWithText("Moneda: USD").assertExists()
        compose.onNodeWithContentDescription("Importe máximo").assertTextContains("120.25")
        compose.onNodeWithContentDescription("Mes anterior").assertDoesNotExist()

        compose.onNodeWithText("Cancelar").performScrollTo().performClick()
        pressBack()
        compose.waitUntil(5_000) { vuelven.get() == 2 }
        assertEquals(0, posts.get())
        assertEquals(0, patches.get())
    }

    // Verifica el comportamiento: pide confirmación y actualiza el listado al desactivar.
    @Test
    fun pideConfirmacionYActualizaElListadoAlDesactivar() {
        mostrar(listado = true)
        esperarHabilitado("Desactivar")
        compose.onNodeWithText("Desactivar").performScrollTo().performClick()
        compose.onNodeWithText("El presupuesto dejará de estar activo. Sus registros se conservarán.")
            .assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(0, patches.get())

        compose.onNodeWithText("Desactivar").performScrollTo().performClick()
        compose.onNode(hasText("Desactivar") and hasAnyAncestor(isDialog())).performClick()
        esperarTexto("Todavía no tienes presupuestos.")
        compose.onNodeWithText("Desactivado").assertDoesNotExist()
        compose.onNodeWithText("Archivados").performClick()
        esperarTexto("Desactivado")
        compose.onNodeWithText("Presupuestos archivados").assertExists()
        compose.onNodeWithText("Editar").assertDoesNotExist()
        compose.onNodeWithText("Desactivar").assertDoesNotExist()
        assertEquals(1, patches.get())
    }

    // Verifica el comportamiento: cancelar restauracion y confirmar mueve la tarjeta de archivados a activos.
    @Test
    fun cancelarRestauracionYConfirmarMueveLaTarjetaDeArchivadosAActivos() {
        mostrar(listado = true, inicialmenteArchivado = true)
        esperarTexto("Todavía no tienes presupuestos.")
        compose.onNodeWithText("Archivados").performClick()
        esperarHabilitado("Restaurar")
        compose.onNodeWithText("Restaurar").performClick()
        compose.onNodeWithText("El presupuesto volverá a aparecer entre los activos.").assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(0, patches.get())
        compose.onNodeWithText("Desactivado").assertExists()

        compose.onNodeWithText("Restaurar").performClick()
        compose.onNode(hasText("Restaurar") and hasAnyAncestor(isDialog())).performClick()
        esperarTexto("Todavía no tienes presupuestos archivados")
        compose.onNodeWithText("Atrás").performClick()
        esperarHabilitado("Editar")
        compose.onNodeWithText("Restaurar").assertDoesNotExist()
        assertEquals(1, patches.get())
    }

    // Espera a que el texto indicado aparezca en la interfaz.
    private fun esperarTexto(texto: String) {
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(texto)).fetchSemanticsNodes().isNotEmpty() }
    }

    // Espera a que el control indicado quede habilitado.
    private fun esperarHabilitado(texto: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(texto) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    // Muestra el flujo de presupuestos con la respuesta HTTP simulada para la prueba.
    private fun mostrar(
        presupuesto: PresupuestoResponse? = null,
        listado: Boolean = false,
        inicialmenteArchivado: Boolean = false
    ) {
        val inactivo = AtomicBoolean(inicialmenteArchivado)
        val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            val (codigo, cuerpo) = when (solicitud.url().encodedPath()) {
                "/presupuestos/$ID/desactivar" -> {
                    check(solicitud.method() == "PATCH")
                    patches.incrementAndGet()
                    inactivo.set(true)
                    204 to ""
                }
                "/presupuestos/$ID/restaurar" -> {
                    check(solicitud.method() == "PATCH")
                    patches.incrementAndGet()
                    inactivo.set(false)
                    204 to ""
                }
                "/presupuestos" -> if (solicitud.method() == "GET") {
                    val estado = if (inactivo.get()) "INACTIVE" else "ACTIVE"
                    200 to """[{"id":"$ID","category_id":"$CATEGORIA","category_name":"Alimentación",
                        "account_id":"$CUENTA","account_name":"Dólares","month_start":"2026-12-01",
                        "currency":"USD","amount":"120.25","status":"$estado"}]"""
                } else respuestaCreacion(solicitud)
                "/categorias" -> 200 to """[{"id":"$CATEGORIA","name":"Alimentación"}]"""
                "/cuentas" -> 200 to """[{"id":"$CUENTA","name":"Dólares","currency":"USD",
                    "opening_on":"2020-01-01","available_balance":"0.00","reserved_balance":"0.00"}]"""
                else -> {
                    check(solicitud.method() != "PATCH")
                    error("Ruta inesperada.")
                }
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1)
                .code(codigo).message("Respuesta aislada")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo)).build()
        }.build()
        val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val modelo = PresupuestosViewModel(PresupuestosRepository(api))
        compose.setContent {
            val actividad = LocalContext.current
            val localizado = remember(actividad) {
                val configuracion = Configuration(actividad.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag("es-PE"))
                }
                actividad.createConfigurationContext(configuracion)
            }
            ContextoLocalizadoQori(localizado) {
                MaterialTheme {
                    if (listado) {
                        var archivados by remember { mutableStateOf(false) }
                        PresupuestosScreen(
                            token = "Bearer prueba", modelo = modelo, archivados = archivados,
                            onBack = { archivados = false }, onArchivados = { archivados = true }
                        )
                    } else {
                        CrearPresupuestoScreen("Bearer prueba", modelo, { vuelven.incrementAndGet() },
                            { guardados.incrementAndGet() }, presupuesto)
                    }
                }
            }
        }
    }

    // Construye la respuesta HTTP de creación correspondiente a la solicitud simulada.
    private fun respuestaCreacion(solicitud: okhttp3.Request): Pair<Int, String> {
        check(solicitud.method() == "POST")
        posts.incrementAndGet()
        val contenido = okio.Buffer()
        checkNotNull(solicitud.body()).writeTo(contenido)
        val json = com.google.gson.JsonParser.parseString(contenido.readUtf8()).asJsonObject
        json.addProperty("id", ID)
        json.addProperty("category_name", "Alimentación")
        json.addProperty("account_name", "Dólares")
        json.addProperty("status", "ACTIVE")
        return 201 to json.toString()
    }

    private companion object {
        const val ID = "55f1df5d-3920-4148-aa18-068844d5552a"
        const val CATEGORIA = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val CUENTA = "a0a0e4b8-a4d9-466b-83f4-fcabf57c766d"
    }
}
