package com.qori.app

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.DatePicker
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.qori.app.data.remote.ApiService
import com.qori.app.repository.AgendaRepository
import com.qori.app.repository.ConfirmacionesPendientes
import com.qori.app.repository.ExpenseRepository
import com.qori.app.repository.IncomeRepository
import com.qori.app.ui.screens.ExpenseScreen
import com.qori.app.ui.screens.IncomeScreen
import com.qori.app.ui.screens.ProgramacionDialog
import com.qori.app.navigation.ContextoLocalizadoQori
import com.qori.app.viewmodel.AgendaViewModel
import com.qori.app.viewmodel.ConfirmacionAnteriorViewModel
import com.qori.app.viewmodel.ExpenseViewModel
import com.qori.app.viewmodel.IncomeViewModel
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class SelectorFechaTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ingresoMantieneDatosYEnviaLaFechaConfirmada() = probarFormulario(esGasto = false)

    @Test fun gastoMantieneDatosYEnviaLaFechaConfirmada() = probarFormulario(esGasto = true)

    @Test fun programacionSeleccionaUnaFechaYSaleSinPerderLosCampos() {
        val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val peticion = cadena.request()
            Response.Builder().request(peticion).protocol(Protocol.HTTP_1_1).code(200).message("Prueba local")
                .body(ResponseBody.create(MediaType.get("application/json"), "[]")).build()
        }.build()
        val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val modelo = AgendaViewModel(AgendaRepository(api))
        compose.setContent {
            val actividad = LocalContext.current
            val localizado = remember(actividad) {
                val configuracion = Configuration(actividad.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag("es-PE"))
                }
                ContextThemeWrapper(actividad.createConfigurationContext(configuracion), actividad.theme)
            }
            ContextoLocalizadoQori(localizado) {
                MaterialTheme { ProgramacionDialog("Bearer prueba", modelo) {} }
            }
        }
        compose.onNode(hasSetTextAction() and hasText("Importe")).performScrollTo().performTextInput("7.20")
        val hoy = LocalDate.now(ZoneId.of("America/Lima"))
        val formato = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.forLanguageTag("es-PE"))
        compose.onNodeWithText(hoy.format(formato)).performScrollTo().performClick()
        cambiarDia(hoy.plusDays(2))
        onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(click())
        compose.onNodeWithText(hoy.format(formato)).assertExists()
        compose.onNodeWithText(hoy.format(formato)).performScrollTo().performClick()
        cambiarDia(hoy.plusDays(1))
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        compose.onNodeWithText(hoy.plusDays(1).format(formato)).assertExists()
        compose.onNodeWithText("7.20").assertExists()
        compose.onNodeWithText("Programar movimiento").assertExists()
    }

    private fun probarFormulario(esGasto: Boolean) {
        val enviado = AtomicReference<JsonObject>()
        val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val peticion = cadena.request()
            val respuesta = when (peticion.url().encodedPath()) {
                "/cuentas" -> """[{"id":"$CUENTA","name":"Caja","currency":"PEN","opening_on":"2000-01-01",
                    "available_balance":"100.00","reserved_balance":"0.00"}]"""
                "/categorias" -> """[{"id":"$CATEGORIA","name":"Categoría de prueba"}]"""
                if (esGasto) "/movimientos/gastos" else "/movimientos/ingresos" -> {
                    val buffer = Buffer()
                    checkNotNull(peticion.body()).writeTo(buffer)
                    enviado.set(JsonParser.parseString(buffer.readUtf8()).asJsonObject)
                    """{"id":"$CUENTA"}"""
                }
                else -> error("Solicitud inesperada.")
            }
            Response.Builder().request(peticion).protocol(Protocol.HTTP_1_1)
                .code(if (peticion.method() == "POST") 201 else 200).message("Prueba local")
                .body(ResponseBody.create(MediaType.get("application/json"), respuesta)).build()
        }.build()
        val api = Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.toPath()
        val directorio = Files.createTempDirectory(cache, "selector-fecha").toFile()
        val tipo = if (esGasto) ConfirmacionesPendientes.Tipo.GASTO else ConfirmacionesPendientes.Tipo.INGRESO
        val pendientes = ConfirmacionesPendientes(directorio, UUID.randomUUID(), tipo)
        val anterior = ConfirmacionAnteriorViewModel(SavedStateHandle(), esGasto)
        compose.setContent {
            val actividad = LocalContext.current
            val contextoIdioma = remember(actividad) {
                val configuracion = Configuration(actividad.resources.configuration)
                configuracion.setLocale(Locale.forLanguageTag("es-PE"))
                ContextThemeWrapper(actividad.createConfigurationContext(configuracion), actividad.theme)
            }
            CompositionLocalProvider(LocalContext provides contextoIdioma, LocalResources provides contextoIdioma.resources) {
                MaterialTheme {
                    if (esGasto) {
                        val modelo = remember { ExpenseViewModel(pendientes, anterior, ExpenseRepository(api)) }
                        ExpenseScreen("Bearer prueba", {}, {}, modelo)
                    } else {
                        val modelo = remember { IncomeViewModel(pendientes, anterior, IncomeRepository(api)) }
                        IncomeScreen("Bearer prueba", {}, {}, modelo)
                    }
                }
            }
        }

        val categoria = if (esGasto) "Categoría de gasto" else "Categoría de ingreso"
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("Cuenta")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cuenta").performScrollTo().performClick()
        compose.onNodeWithText("Caja · PEN").performClick()
        compose.onNodeWithText(categoria).performScrollTo().performClick()
        compose.onNodeWithText("Categoría de prueba").performClick()
        val importe = compose.onNode(hasSetTextAction())
        importe.performScrollTo().performTextInput("12.50")

        val hoy = LocalDate.now(ZoneId.of("America/Lima"))
        val formato = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        compose.onNodeWithText(hoy.format(formato)).performScrollTo().performClick()
        cambiarDia(hoy.minusDays(2))
        onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(click())
        compose.onNodeWithText(hoy.format(formato)).assertExists()

        val fecha = hoy.minusDays(1)
        compose.onNodeWithText(hoy.format(formato)).performScrollTo().performClick()
        cambiarDia(fecha)
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        compose.onNodeWithText(fecha.format(formato)).assertExists()

        val confirmar = if (esGasto) "Confirmar gasto" else "Confirmar ingreso"
        compose.onNodeWithText(confirmar).performScrollTo().performClick()
        compose.waitUntil(5_000) { enviado.get() != null }
        val solicitud = checkNotNull(enviado.get())
        assertEquals(fecha.toString(), solicitud.get("occurred_on").asString)
        assertEquals(CUENTA, solicitud.get("account_id").asString)
        assertEquals(CATEGORIA, solicitud.get("category_id").asString)
        assertEquals(0, "12.50".toBigDecimal().compareTo(solicitud.get("amount").asBigDecimal))
    }

    private fun cambiarDia(fecha: LocalDate) {
        onView(isAssignableFrom(DatePicker::class.java)).inRoot(isDialog()).perform(object : ViewAction {
            override fun getConstraints() = isAssignableFrom(DatePicker::class.java)
            override fun getDescription() = "Seleccionar fecha de prueba"
            override fun perform(uiController: UiController, view: View) {
                (view as DatePicker).updateDate(fecha.year, fecha.monthValue - 1, fecha.dayOfMonth)
                uiController.loopMainThreadUntilIdle()
            }
        })
    }

    private companion object {
        const val CUENTA = "3316869d-ee1e-4221-99d9-ca3f8f722f6a"
        const val CATEGORIA = "a0a0e4b8-a4d9-466b-83f4-fcabf57c766d"
    }
}
