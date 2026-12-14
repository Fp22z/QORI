package com.qori.app

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.qori.app.data.remote.ApiService
import com.qori.app.navigation.ContextoLocalizadoQori
import com.qori.app.repository.ReportesRepository
import com.qori.app.ui.screens.ReportesScreen
import com.qori.app.viewmodel.ReportesViewModel
import com.qori.app.viewmodel.TipoReporte
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import okhttp3.OkHttpClient
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ReportesEntradaTest {
    @get:Rule val compose = createComposeRule()

    @Test fun abreReportesConElIdiomaDeQoriYPermiteVolver() {
        val regresos = AtomicInteger()
        val api = apiReportes()
        val modelo = ReportesViewModel(ReportesRepository(api))
        compose.setContent {
            val actividad = LocalContext.current
            val localizado = remember(actividad) {
                val configuracion = Configuration(actividad.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag("es-PE"))
                }
                ContextThemeWrapper(actividad.createConfigurationContext(configuracion), actividad.theme)
            }
            ContextoLocalizadoQori(localizado) {
                MaterialTheme { ReportesScreen("Bearer prueba", modelo) { regresos.incrementAndGet() } }
            }
        }
        compose.onNodeWithText("Consultar").assertExists()
        for ((tipo, fila) in listOf(
            TipoReporte.MOVIMIENTOS to "Ingreso de prueba",
            TipoReporte.PLANIFICACION to "Presupuesto de prueba",
            TipoReporte.GRUPO to "Grupo de prueba"
        )) {
            compose.runOnIdle {
                modelo.consultar("Bearer prueba", tipo, "2026-12-01", "2026-12-02", "PEN", "grupo")
            }
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText(fila, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Exportar CSV").assertExists()
        }
        compose.onNodeWithText("Volver a Planificar").performClick()
        assertEquals(1, regresos.get())
    }

    private fun apiReportes(): ApiService {
        val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val peticion = cadena.request()
            val (tipo, nombre) = when (peticion.url().encodedPath().substringAfterLast('/')) {
                "movimientos" -> "INCOME" to "Ingreso de prueba"
                "planificacion" -> "BUDGET" to "Presupuesto de prueba"
                "grupo" -> "SHARE" to "Grupo de prueba"
                else -> error("Ruta inesperada")
            }
            val respuesta = """[{"tipo":"$tipo","nombre":"$nombre","moneda":"PEN","importe":"15.50"}]"""
            Response.Builder().request(peticion).protocol(Protocol.HTTP_1_1).code(200)
                .message("Prueba local").body(ResponseBody.create(MediaType.get("application/json"), respuesta)).build()
        }.build()
        return Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    }
}
