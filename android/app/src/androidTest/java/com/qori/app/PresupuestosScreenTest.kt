package com.qori.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.PresupuestosRepository
import com.qori.app.ui.screens.CrearPresupuestoScreen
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
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class PresupuestosScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val vuelven = AtomicInteger()
    private val guardados = AtomicInteger()
    private val posts = AtomicInteger()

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

    @Test
    fun cancelarYAtrasVuelvenSinEnviarPresupuesto() {
        mostrar()
        compose.onNodeWithText("Cancelar").performScrollTo().performClick()
        pressBack()
        compose.waitUntil(5_000) { vuelven.get() == 2 }
        assertEquals(0, posts.get())
    }

    private fun esperarHabilitado(texto: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(texto) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun mostrar() {
        val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            val (codigo, cuerpo) = when (solicitud.url().encodedPath()) {
                "/categorias" -> 200 to """[{"id":"$CATEGORIA","name":"Alimentación"}]"""
                "/cuentas" -> 200 to """[{"id":"$CUENTA","name":"Dólares","currency":"USD",
                    "opening_on":"2020-01-01","available_balance":"0.00","reserved_balance":"0.00"}]"""
                else -> {
                    posts.incrementAndGet()
                    val contenido = okio.Buffer()
                    checkNotNull(solicitud.body()).writeTo(contenido)
                    val json = com.google.gson.JsonParser.parseString(contenido.readUtf8()).asJsonObject
                    json.addProperty("id", "55f1df5d-3920-4148-aa18-068844d5552a")
                    json.addProperty("category_name", "Alimentación")
                    json.addProperty("account_name", "Dólares")
                    json.addProperty("status", "ACTIVE")
                    201 to json.toString()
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
            MaterialTheme {
                CrearPresupuestoScreen("Bearer prueba", modelo, { vuelven.incrementAndGet() },
                    { guardados.incrementAndGet() })
            }
        }
    }

    private companion object {
        const val CATEGORIA = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val CUENTA = "a0a0e4b8-a4d9-466b-83f4-fcabf57c766d"
    }
}
