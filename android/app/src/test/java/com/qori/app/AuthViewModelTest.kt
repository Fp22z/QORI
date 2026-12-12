package com.qori.app

import com.qori.app.data.remote.ApiService
import com.qori.app.data.remote.crearApiPrivada
import com.qori.app.repository.AccountsRepository
import com.qori.app.repository.AuthRepository
import com.qori.app.viewmodel.AuthViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AuthViewModelTest {
    @get:Rule
    val temporales = TemporaryFolder()

    // Verifica el comportamiento: un 401 privado cierra la sesión vigente.
    @Test
    fun un401PrivadoCierraLaSesionVigente() = runBlocking {
        conEscenario {
            iniciar()
            val sesion = checkNotNull(auth.sesionActual)

            assertEquals(401, cuentas(sesion).obtenerCuentas("Bearer token-prueba").code())
            esperarAuth()

            assertNull(auth.sesionActual)
            assertEquals(AuthViewModel.Aviso.SESION_EXPIRADA, auth.aviso)
            assertEquals(listOf("POST /auth/login", "GET /auth/me", "GET /cuentas"), solicitudes)
        }
    }

    // Verifica el comportamiento: un 401 tardio de a no cierra la sesión de b.
    @Test
    fun un401TardioDeANoCierraLaSesionDeB() = comprobar401Tardio(USUARIO_B)

    // Verifica el comportamiento: un 401 tardio no cierra un nuevo login del mismo usuario con el mismo token.
    @Test
    fun un401TardioNoCierraUnNuevoLoginDelMismoUsuarioConElMismoToken() =
        comprobar401Tardio(USUARIO_A)

    // Comprueba que una respuesta 401 tardía no cierre la sesión iniciada después.
    private fun comprobar401Tardio(nuevoUsuario: UUID) = runBlocking {
        conEscenario {
            iniciar()
            val anterior = checkNotNull(auth.sesionActual)
            val entregar = CountDownLatch(1)
            val enCurso = CompletableDeferred<Unit>()
            antesDeResponderCuentas = {
                enCurso.complete(Unit)
                check(entregar.await(5, TimeUnit.SECONDS))
            }

            val consulta = async { cuentas(anterior).obtenerCuentas("Bearer token-prueba") }
            try {
                withTimeout(5_000) { enCurso.await() }
                auth.cerrarSesion(anterior.generacion)
                esperarAuth()
                iniciar(nuevoUsuario)
                val actual = checkNotNull(auth.sesionActual)
                assertEquals(nuevoUsuario, actual.usuarioId)
                assertNotEquals(anterior.generacion, actual.generacion)
                assertEquals(anterior.usuario.access_token, actual.usuario.access_token)
                entregar.countDown()

                assertEquals(401, withTimeout(5_000) { consulta.await() }.code())
                esperarAuth()
                assertEquals(actual.generacion, auth.sesionActual?.generacion)
                assertEquals(AuthViewModel.Aviso.USUARIO_VERIFICADO, auth.aviso)
            } finally {
                entregar.countDown()
            }
        }
    }

    // Verifica el comportamiento: credenciales incorrectas no disparan expiracion global.
    @Test
    fun credencialesIncorrectasNoDisparanExpiracionGlobal() = runBlocking {
        conEscenario {
            // Otra instancia activa permite comprobar que el 401 de login no se publica globalmente.
            iniciar()
            val activa = checkNotNull(auth.sesionActual)
            val otroLogin = AuthViewModel(AuthRepository(apiPublica), alcance)
            codigoLogin = 401

            otroLogin.iniciarSesion("prueba@example.invalid", "incorrecta")
            esperarAuth()

            assertNull(otroLogin.sesionActual)
            assertEquals(AuthViewModel.Aviso.ERROR_INICIO, otroLogin.aviso)
            assertEquals(activa.generacion, auth.sesionActual?.generacion)
            assertEquals(listOf("POST /auth/login", "GET /auth/me", "POST /auth/login"), solicitudes)
        }
    }

    // Verifica el comportamiento: rechazar auth me no abre una sesión ni produce un aviso de expiracion privada.
    @Test
    fun rechazarAuthMeNoAbreUnaSesionNiProduceUnAvisoDeExpiracionPrivada() = runBlocking {
        conEscenario {
            codigoMe = 401
            iniciar()

            assertNull(auth.sesionActual)
            assertEquals(AuthViewModel.Aviso.ERROR_VERIFICACION, auth.aviso)
        }
    }

    // Verifica el comportamiento: el logout es local e inmediato aunque falle el cierre remoto.
    @Test
    fun elLogoutEsLocalEInmediatoAunqueFalleElCierreRemoto() = runBlocking {
        conEscenario {
            iniciar()
            val sesion = checkNotNull(auth.sesionActual)
            falloLogout = true

            auth.cerrarSesion(sesion.generacion)
            assertNull(auth.sesionActual)
            assertEquals(AuthViewModel.Aviso.SESION_CERRADA, auth.aviso)
            auth.cerrarSesion(sesion.generacion)
            esperarAuth()

            assertNull(auth.sesionActual)
            assertFalse(auth.operacionEnCurso)
            assertEquals(AuthViewModel.Aviso.ERROR_CIERRE, auth.aviso)
            assertTrue(tokenLogoutCorrecto)
            assertEquals(1, solicitudes.count { it == "POST /auth/logout" })
        }
    }

    // Verifica el comportamiento: no duplica login mientras auth me sigue en curso.
    @Test
    fun noDuplicaLoginMientrasAuthMeSigueEnCurso() = runBlocking {
        conEscenario {
            auth.iniciarSesion("prueba@example.invalid", "prueba")
            assertTrue(auth.operacionEnCurso)
            auth.iniciarSesion("prueba@example.invalid", "prueba")
            esperarAuth()

            assertEquals(listOf("POST /auth/login", "GET /auth/me"), solicitudes)
            assertFalse(auth.operacionEnCurso)
        }
    }

    // Verifica el comportamiento: cerrar y cambiar de cuenta no toca los archivos PENdientes ni envía post financieros.
    @Test
    fun cerrarYCambiarDeCuentaNoTocaLosArchivosPendientesNiEnviaPostFinancieros() = runBlocking {
        val directorio = temporales.newFolder()
        val respaldos = listOf(
            Triple("INGRESO", USUARIO_A, "119ffced-2ec8-4689-b758-ae76b507b84c"),
            Triple("GASTO", USUARIO_A, "8221664a-472c-4808-9d8d-e181502195cd"),
            Triple("GASTO", USUARIO_B, "cb34afac-aafb-4f28-9744-fca888aac567")
        ).associate { (tipo, usuario, id) ->
            "confirmacion-$tipo-$usuario.json" to """
                {"accountId":"cuenta","categoryId":"categoria","date":"2026-01-01",
                 "amount":"12.50","requestId":"$id","estadoEnvio":"PRIMER_ENVIO"}
            """.trimIndent()
        }
        respaldos.forEach { (nombre, contenido) -> directorio.resolve(nombre).writeText(contenido) }

        conEscenario {
            iniciar()
            auth.cerrarSesion(checkNotNull(auth.sesionActual).generacion)
            esperarAuth()
            iniciar(USUARIO_B)
            auth.cerrarSesion(checkNotNull(auth.sesionActual).generacion)
            esperarAuth()
            iniciar()

            assertEquals(USUARIO_A, auth.sesionActual?.usuarioId)
            assertEquals(respaldos, directorio.listFiles()!!.associate { it.name to it.readText() })
            assertEquals(
                listOf(
                    "POST /auth/login", "GET /auth/me", "POST /auth/logout",
                    "POST /auth/login", "GET /auth/me", "POST /auth/logout",
                    "POST /auth/login", "GET /auth/me"
                ),
                solicitudes
            )
        }
    }

    // Ejecuta el escenario con un alcance aislado y lo cancela al terminar o vencer el tiempo límite.
    private suspend fun CoroutineScope.conEscenario(bloque: suspend Escenario.() -> Unit) {
        val alcance = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            withTimeout(10_000) { Escenario(alcance).bloque() }
        } finally {
            alcance.cancel()
        }
    }

    private class Escenario(val alcance: CoroutineScope) {
        val solicitudes = CopyOnWriteArrayList<String>()
        @Volatile var usuario = USUARIO_A
        @Volatile var codigoLogin = 200
        @Volatile var codigoMe = 200
        @Volatile var falloLogout = false
        @Volatile var tokenLogoutCorrecto = false
        @Volatile var antesDeResponderCuentas: () -> Unit = {}

        private val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
            val solicitud = cadena.request()
            val ruta = solicitud.url().encodedPath()
            solicitudes.add("${solicitud.method()} $ruta")

            val (codigo, cuerpo) = when (ruta) {
                "/auth/login" -> codigoLogin to """{"access_token":"token-prueba","estado":"OK","mensaje":"","nombre":"","correo":"","refresh_token":"","token_type":"bearer","expires_in":60}"""
                "/auth/me" -> codigoMe to """{"user_id":"$usuario","nombre":"Prueba","correo":"prueba@example.invalid"}"""
                "/auth/logout" -> {
                    tokenLogoutCorrecto = solicitud.header("Authorization") == "Bearer token-prueba"
                    if (falloLogout) throw IOException("Cierre remoto simulado")
                    200 to """{"estado":"OK"}"""
                }
                "/cuentas" -> {
                    antesDeResponderCuentas()
                    401 to """{"detail":"Sesión inválida"}"""
                }
                else -> error("Ruta inesperada: $ruta")
            }

            // Respuesta local. No se abre una conexión de red.
            Response.Builder()
                .request(solicitud)
                .protocol(Protocol.HTTP_1_1)
                .code(codigo)
                .message("Prueba aislada")
                .body(ResponseBody.create(MediaType.get("application/json"), cuerpo))
                .build()
        }.build()

        private val retrofit = Retrofit.Builder()
            .client(cliente)
            .baseUrl("https://qori.invalid/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()

        val apiPublica = retrofit.create(ApiService::class.java)
        val auth = AuthViewModel(AuthRepository(apiPublica), alcance)

        // Crea el repositorio de cuentas asociado a la sesión indicada.
        fun cuentas(sesion: AuthViewModel.Sesion): AccountsRepository =
            AccountsRepository(retrofit.crearApiPrivada(cliente) { auth.expirarSesion(sesion.generacion) })

        // Inicia la sesión de prueba con el identificador de usuario indicado.
        suspend fun iniciar(id: UUID = USUARIO_A) {
            usuario = id
            auth.iniciarSesion("prueba@example.invalid", "prueba")
            esperarAuth()
        }

        // Espera a que finalice la comprobación de autenticación en curso.
        suspend fun esperarAuth() {
            alcance.coroutineContext.job.children.toList().joinAll()
        }
    }

    private companion object {
        val USUARIO_A: UUID = UUID.fromString("5ee799a2-b30a-46af-9b3e-f96af697ab18")
        val USUARIO_B: UUID = UUID.fromString("c05861e5-666a-4072-820d-2f05a2ef1a4f")
    }
}

