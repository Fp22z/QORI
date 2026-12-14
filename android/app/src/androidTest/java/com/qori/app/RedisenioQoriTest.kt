package com.qori.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.qori.app.data.remote.ApiService
import com.qori.app.navigation.BarraNavegacion
import com.qori.app.navigation.ContextoLocalizadoQori
import com.qori.app.navigation.Pantalla
import com.qori.app.repository.AccountsRepository
import com.qori.app.repository.BalancesRepository
import com.qori.app.repository.GruposRepository
import com.qori.app.repository.HistorialRepository
import com.qori.app.repository.IndicadoresRepository
import com.qori.app.repository.MetasRepository
import com.qori.app.repository.PresupuestosRepository
import com.qori.app.repository.ProfileRepository
import com.qori.app.repository.ReservaMetaPendiente
import com.qori.app.ui.screens.AccountsScreen
import com.qori.app.ui.screens.GruposScreen
import com.qori.app.ui.screens.HomeScreen
import com.qori.app.ui.screens.IndicadoresDashboard
import com.qori.app.ui.screens.LoginScreen
import com.qori.app.ui.screens.MetasScreen
import com.qori.app.ui.screens.MovimientosScreen
import com.qori.app.ui.screens.PlanificarScreen
import com.qori.app.ui.screens.PresupuestosScreen
import com.qori.app.ui.screens.ProfileScreen
import com.qori.app.ui.screens.SaldosInicio
import com.qori.app.ui.theme.ProyectoQoriTheme
import com.qori.app.viewmodel.AccountsViewModel
import com.qori.app.viewmodel.BalancesViewModel
import com.qori.app.viewmodel.DashboardViewModel
import com.qori.app.viewmodel.GruposViewModel
import com.qori.app.viewmodel.HistorialViewModel
import com.qori.app.viewmodel.MetasViewModel
import com.qori.app.viewmodel.PresupuestosViewModel
import com.qori.app.viewmodel.ProfileViewModel
import com.qori.app.viewmodel.ReservasMetaViewModel
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.Locale
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RedisenioQoriTest {
    @get:Rule val compose = createComposeRule()

    @Test fun muestraSeccionesYAccionesConDatosAislados() {
        val api = apiDePrueba()
        val instrumentacion = InstrumentationRegistry.getInstrumentation()
        val balance = BalancesViewModel(BalancesRepository(api))
        val dashboard = DashboardViewModel(IndicadoresRepository(api))
        val cuentas = AccountsViewModel(AccountsRepository(api), { false })
        val movimientos = HistorialViewModel(HistorialRepository(api))
        val grupos = GruposViewModel(GruposRepository(api))
        val perfil = ProfileViewModel(ProfileRepository(api))
        val presupuestos = PresupuestosViewModel(PresupuestosRepository(api))
        val repositorioMetas = MetasRepository(api)
        val metas = MetasViewModel(repositorioMetas)
        val reservas = ReservasMetaViewModel(repositorioMetas, ReservaMetaPendiente(
            instrumentacion.targetContext.cacheDir, UUID(0, 1)
        ))
        val token = "Bearer prueba"
        compose.setContent {
            val actividad = LocalContext.current
            val localizado = remember(actividad) {
                val config = Configuration(actividad.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag("es-PE"))
                }
                ContextThemeWrapper(actividad.createConfigurationContext(config), actividad.theme)
            }
            ContextoLocalizadoQori(localizado) {
                ProyectoQoriTheme(darkTheme = false) {
                    var pantalla by remember { mutableStateOf(Pantalla.LOGIN) }
                    val pestana = when (pantalla) {
                        Pantalla.METAS, Pantalla.PRESUPUESTOS -> Pantalla.PLANIFICAR
                        else -> pantalla
                    }
                    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), bottomBar = {
                        if (pestana.esSeccionPrincipal) BarraNavegacion(pestana, true) { pantalla = it }
                    }) { espacio ->
                        Box(Modifier.padding(espacio).consumeWindowInsets(espacio)) {
                            when (pantalla) {
                                Pantalla.LOGIN -> LoginScreen({ _, _ -> }, { pantalla = Pantalla.INICIO })
                                Pantalla.INICIO -> HomeScreen("Persona de prueba", "qori@example.invalid", {},
                                    { pantalla = Pantalla.CUENTAS }, { pantalla = Pantalla.PERFIL },
                                    indicadores = { SaldosInicio(token, balance); IndicadoresDashboard(token, dashboard) })
                                Pantalla.CUENTAS -> AccountsScreen(token, {}, {}, {}, {}, cuentas, {})
                                Pantalla.MOVIMIENTOS -> MovimientosScreen(token, {}, {}, {}, movimientos, {})
                                Pantalla.PLANIFICAR -> PlanificarScreen(
                                    { pantalla = Pantalla.PRESUPUESTOS }, { pantalla = Pantalla.METAS }, {}, {}, {}
                                )
                                Pantalla.PRESUPUESTOS -> PresupuestosScreen(
                                    token, presupuestos, onBack = { pantalla = Pantalla.PLANIFICAR }
                                )
                                Pantalla.METAS -> MetasScreen(token, metas, reservas) { pantalla = Pantalla.PLANIFICAR }
                                Pantalla.GRUPOS -> GruposScreen(token, grupos) { pantalla = Pantalla.INICIO }
                                Pantalla.PERFIL -> ProfileScreen(token, "qori@example.invalid",
                                    { pantalla = Pantalla.INICIO }, { _, _ -> }, perfil, {})
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
        captura("01-acceso", "Organiza tus finanzas")
        compose.onNodeWithText("regístrate", substring = true, ignoreCase = true).performClick()
        compose.waitUntil(7_000) {
            compose.onAllNodes(hasText(" USD", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        captura("02-inicio", "Resultado del período")
        irAPestana("Cuentas")
        captura("03-cuentas", "Cuenta de prueba")
        compose.onNodeWithContentDescription("Gestionar cuenta").performClick()
        compose.onNodeWithText("Editar cuenta").assertExists()
        pressBack()
        irAPestana("Movimientos")
        captura("04-movimientos", "Compra de prueba")
        compose.onNodeWithContentDescription("Acciones del movimiento").performClick()
        compose.onNodeWithText("Editar movimiento").assertExists()
        compose.onNodeWithText("Anular movimiento").assertExists()
        pressBack()
        irAPestana("Planificar")
        captura("05-planificar", "Presupuestos")
        compose.onNodeWithText("Presupuestos").performClick()
        captura("06-presupuestos", "Alimentación de prueba")
        compose.onNodeWithText("Ver ejecución").performClick()
        captura("06-presupuestos", "Utilizado: 60%")
        compose.onNodeWithText("Cerrar").performClick()
        irAPestana("Planificar")
        compose.onNodeWithText("Metas de ahorro").performClick()
        captura("07-metas", "Fondo de prueba")
        irAPestana("Grupos")
        captura("08-grupos", "Grupo de prueba")
        irAPestana("Inicio")
        compose.onNodeWithText("P").performClick()
        compose.onNodeWithText("Mi perfil").performClick()
        captura("09-perfil", "Guardar cambios")
    }

    @Test fun accesoEnInglesCabeEnUnaVentanaEstrecha() {
        compose.setContent {
            val actividad = LocalContext.current
            val localizado = remember(actividad) {
                val config = Configuration(actividad.resources.configuration).apply {
                    setLocale(Locale.US)
                    fontScale = 1.25f
                }
                ContextThemeWrapper(actividad.createConfigurationContext(config), actividad.theme)
            }
            ContextoLocalizadoQori(localizado) {
                ProyectoQoriTheme(darkTheme = true) {
                    Box(Modifier.widthIn(max = 320.dp)) {
                        LoginScreen({ _, _ -> }, {})
                    }
                }
            }
        }
        compose.onNodeWithText("Organize your finances").assertIsDisplayed()
        compose.onNodeWithText("Forgot your password?", ignoreCase = true).assertIsDisplayed()
    }

    @Test fun muestraEstadoVacioDeCuentasYConservaLaAccionDeCrear() {
        val modelo = AccountsViewModel(AccountsRepository(apiDePrueba(vacio = true)), { false })
        compose.setContent {
            val actividad = LocalContext.current
            val contexto = remember(actividad) {
                val config = Configuration(actividad.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag("es-PE"))
                }
                ContextThemeWrapper(actividad.createConfigurationContext(config), actividad.theme)
            }
            ContextoLocalizadoQori(contexto) {
                ProyectoQoriTheme(darkTheme = false) {
                    AccountsScreen("Bearer prueba", {}, {}, {}, {}, modelo, {})
                }
            }
        }
        compose.waitUntil(7_000) {
            compose.onAllNodes(hasText("Todavía no tienes cuentas", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Agregar cuenta", substring = true).assertIsDisplayed()
    }

    private fun irAPestana(nombre: String) {
        val seleccionable = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        compose.onNode(hasText(nombre) and seleccionable).performClick()
    }

    private fun captura(nombre: String, texto: String) {
        compose.waitUntil(7_000) { compose.onAllNodes(hasText(texto)).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasText(texto))[0].assertIsDisplayed()
        if (InstrumentationRegistry.getArguments().getString("qoriCapturas") != "true") return
        val instrumentacion = InstrumentationRegistry.getInstrumentation()
        compose.waitForIdle()
        compose.onRoot().captureToImage()
        instrumentacion.uiAutomation.waitForIdle(300, 4_000)
        val imagen = checkNotNull(instrumentacion.uiAutomation.takeScreenshot())
        val directorio = File(instrumentacion.targetContext.cacheDir, "qori-redisenio-segunda").apply { mkdirs() }
        File(directorio, "$nombre.png").outputStream().use {
            check(imagen.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        imagen.recycle()
    }

    private fun apiDePrueba(vacio: Boolean = false): ApiService {
        val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            check(solicitud.method() == "GET")
            val url = solicitud.url()
            val cuenta = """{"id":"00000000-0000-0000-0000-000000000001","name":"Cuenta de prueba","currency":"PEN"}"""
            val cuerpo = when (url.encodedPath()) {
                "/cuentas" -> if (vacio) "[]" else """[{"id":"00000000-0000-0000-0000-000000000001","name":"Cuenta de prueba","currency":"PEN","opening_on":"2020-01-01","available_balance":"1240.00","reserved_balance":"50.00"}]"""
                "/saldos" -> """{"accounts":[],"totals":[{"currency":"PEN","registered_balance":"1290.00","reserved_balance":"50.00","available_balance":"1240.00"},{"currency":"USD","registered_balance":"120.00","reserved_balance":"0.00","available_balance":"120.00"}]}"""
                "/indicadores" -> """{"desde":"${url.queryParameter("desde")}","hasta":"${url.queryParameter("hasta")}","indicadores":[{"moneda":"PEN","ingresos":1600,"gastos":360,"balance":1240,"movimientos":2}]}"""
                "/movimientos" -> """{"items":[{"id":"00000000-0000-0000-0000-000000000002","type":"EXPENSE","occurred_on":"2026-12-14","amount":90,"account":$cuenta,"category":"Alimentación","description":"Compra de prueba","status":"CONFIRMED","can_manage":true}],"accounts":[$cuenta],"categories":[],"next_cursor":null}"""
                "/presupuestos" -> """[{"id":"00000000-0000-0000-0000-000000000003","category_id":"00000000-0000-0000-0000-000000000006","category_name":"Alimentación de prueba","month_start":"2026-12-01","currency":"PEN","amount":300,"status":"ACTIVE"}]"""
                "/presupuestos/00000000-0000-0000-0000-000000000003/ejecucion" ->
                    """{"limite":300,"ejecutado":180,"restante":120,"porcentaje":60,"moneda":"PEN"}"""
                "/metas" -> """[{"id":"00000000-0000-0000-0000-000000000004","name":"Fondo de prueba","target_amount":1000,"currency":"PEN","status":"ACTIVE","reserved_amount":650,"progress_percent":65}]"""
                "/grupos" -> """[{"id":"00000000-0000-0000-0000-000000000005","nombre":"Grupo de prueba","rol":"OWNER","membresia":"ACTIVE","estado":"ACTIVE"}]"""
                "/perfil" -> """{"display_name":"Persona de prueba","preferred_language":"es","preferred_currency":"PEN","timezone":"America/Lima"}"""
                "/categorias" -> "[]"
                else -> error("Ruta inesperada en la prueba visual.")
            }
            Response.Builder().request(solicitud).protocol(Protocol.HTTP_1_1)
                .code(200).message("Prueba local")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo)).build()
        }.build()
        return Retrofit.Builder().baseUrl("https://qori.invalid/").client(cliente)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    }
}
