package com.qori.app.navigation

import com.qori.app.R
import com.qori.app.repository.AgendaRepository
import com.qori.app.repository.AlertasRepository
import com.qori.app.repository.ReportesRepository
import com.qori.app.ui.screens.AlertasScreen
import com.qori.app.ui.screens.ReportesScreen
import com.qori.app.viewmodel.AlertasViewModel
import com.qori.app.viewmodel.ReportesViewModel
import com.qori.app.ui.screens.AgendaScreen
import com.qori.app.viewmodel.AgendaViewModel
import com.qori.app.ui.LocalMensajesQori
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import java.util.Locale
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qori.app.data.remote.RetrofitClient
import com.qori.app.repository.AccountsRepository
import com.qori.app.repository.BalancesRepository
import com.qori.app.repository.GruposRepository
import com.qori.app.repository.MetasRepository
import com.qori.app.repository.ReservaMetaPendiente
import com.qori.app.repository.CategoriesRepository
import com.qori.app.repository.ConfirmacionesPendientes
import com.qori.app.repository.CreateAccountRepository
import com.qori.app.repository.ExpenseRepository
import com.qori.app.repository.HistorialRepository
import com.qori.app.repository.IncomeRepository
import com.qori.app.repository.PresupuestosRepository
import com.qori.app.repository.IndicadoresRepository
import com.qori.app.repository.MovementCorrectionRepository
import com.qori.app.repository.TransferRepository
import com.qori.app.repository.TransferenciaPendiente
import com.qori.app.repository.ProfileRepository
import com.qori.app.ui.screens.AccountsScreen
import com.qori.app.ui.screens.BalancesScreen
import com.qori.app.ui.screens.CategoriesScreen
import com.qori.app.ui.screens.CreateAccountScreen
import com.qori.app.ui.screens.EditAccountScreen
import com.qori.app.ui.screens.EditMovementScreen
import com.qori.app.ui.screens.ExpenseScreen
import com.qori.app.ui.screens.HomeScreen
import com.qori.app.data.model.PresupuestoResponse
import com.qori.app.ui.screens.PlanificarScreen
import com.qori.app.ui.screens.MetasScreen
import com.qori.app.ui.screens.PresupuestosScreen
import com.qori.app.ui.screens.CrearPresupuestoScreen
import com.qori.app.ui.screens.IndicadoresDashboard
import com.qori.app.ui.screens.SaldosInicio
import com.qori.app.ui.screens.IncomeScreen
import com.qori.app.ui.screens.LoginScreen
import com.qori.app.ui.screens.MovimientosScreen
import com.qori.app.ui.screens.ProfileScreen
import com.qori.app.ui.screens.RecoverPasswordScreen
import com.qori.app.ui.screens.RegistroScreen
import com.qori.app.ui.screens.GruposScreen
import com.qori.app.ui.screens.TransferScreen
import com.qori.app.viewmodel.AccountsViewModel
import com.qori.app.viewmodel.AuthViewModel
import com.qori.app.viewmodel.BalancesViewModel
import com.qori.app.viewmodel.GruposViewModel
import com.qori.app.viewmodel.MetasViewModel
import com.qori.app.viewmodel.ReservasMetaViewModel
import com.qori.app.viewmodel.CategoriesViewModel
import com.qori.app.viewmodel.ConfirmacionAnteriorViewModel
import com.qori.app.viewmodel.CreateAccountViewModel
import com.qori.app.viewmodel.DashboardViewModel
import com.qori.app.viewmodel.EditAccountViewModel
import com.qori.app.viewmodel.ExpenseViewModel
import com.qori.app.viewmodel.HistorialViewModel
import com.qori.app.viewmodel.IncomeViewModel
import com.qori.app.viewmodel.PresupuestosViewModel
import com.qori.app.viewmodel.MovementCorrectionViewModel
import com.qori.app.viewmodel.TransferViewModel
import com.qori.app.viewmodel.ProfileViewModel

// App navigation para dirigir la navegación según la sesión y el destino solicitado.
@Composable
fun AppNavigation(enlaceRecuperacion: android.net.Uri? = null, consumirEnlace: () -> Unit = {}) {
    val contexto = LocalContext.current
    val authViewModel: AuthViewModel = viewModel()
    val preferencias = remember(contexto) {
        contexto.getSharedPreferences("qori_preferencias", android.content.Context.MODE_PRIVATE)
    }
    var idiomaGuardado by remember { mutableStateOf(preferencias.getString("idioma", "es") ?: "es") }
    val idioma = authViewModel.sesionActual?.idioma ?: idiomaGuardado
    SideEffect {
        if (idioma != idiomaGuardado) {
            preferencias.edit().putString("idioma", idioma).apply()
            idiomaGuardado = idioma
        }
    }
    val configuracion = LocalConfiguration.current
    val contextoIdioma = remember(contexto, configuracion, idioma) {
        val local = Configuration(configuracion)
        local.setLocale(Locale.forLanguageTag(idioma))
        ContextThemeWrapper(contexto.createConfigurationContext(local), contexto.theme)
    }
    val recursos = contextoIdioma.resources
    // Buscamos la traducción al mostrar el aviso, aunque haya llegado antes del cambio de idioma.
    val mensajes = remember(contexto, configuracion, recursos, idioma) {
        if (idioma == "es") emptyMap() else {
            val espanol = Configuration(configuracion)
            espanol.setLocale(Locale.forLanguageTag("es"))
            val originales = contexto.createConfigurationContext(espanol).resources
            originales.getStringArray(R.array.mensajes_qori)
                .zip(recursos.getStringArray(R.array.mensajes_qori)).toMap()
        }
    }
    CompositionLocalProvider(LocalMensajesQori provides mensajes) {
        ContextoLocalizadoQori(contextoIdioma) {
            NavegacionQori(authViewModel, enlaceRecuperacion, consumirEnlace)
        }
    }
}

@Composable
internal fun ContextoLocalizadoQori(contexto: android.content.Context, contenido: @Composable () -> Unit) {
    val registroActividad = LocalActivityResultRegistryOwner.current
    val contenidoLocalizado: @Composable () -> Unit = {
        CompositionLocalProvider(
            LocalContext provides contexto,
            LocalResources provides contexto.resources,
            content = contenido
        )
    }
    if (registroActividad == null) contenidoLocalizado()
    else CompositionLocalProvider(LocalActivityResultRegistryOwner provides registroActividad, content = contenidoLocalizado)
}

// Navegacion qori para dirigir la navegación según la sesión y el destino solicitado.
@Composable
private fun NavegacionQori(
    authViewModel: AuthViewModel, enlaceRecuperacion: android.net.Uri?, consumirEnlace: () -> Unit
) {
    val contexto = LocalContext.current
    val recursos = LocalResources.current
    val mensajes = LocalMensajesQori.current
    val pantallaActual = remember { mutableStateOf(Pantalla.LOGIN) }
    val sesion = authViewModel.sesionActual
    val aviso = authViewModel.aviso

    LaunchedEffect(aviso) {
        if (aviso != null) {
            when (aviso) {
                AuthViewModel.Aviso.USUARIO_VERIFICADO -> pantallaActual.value = Pantalla.INICIO
                AuthViewModel.Aviso.SESION_CERRADA,
                AuthViewModel.Aviso.SESION_EXPIRADA,
                AuthViewModel.Aviso.ERROR_CIERRE -> pantallaActual.value = Pantalla.LOGIN
                else -> Unit
            }
            val duracion = if (aviso.breve) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
            Toast.makeText(contexto, mensajes[aviso.mensaje] ?: aviso.mensaje, duracion).show()
            authViewModel.consumirAviso()
        }
    }

    LaunchedEffect(enlaceRecuperacion, sesion) {
        if (enlaceRecuperacion != null) {
            if (sesion == null) pantallaActual.value = Pantalla.RECUPERACION else consumirEnlace()
        }
    }

    if (sesion == null) {
        when (pantallaActual.value) {
            Pantalla.REGISTRO -> {
                val volverAlLogin = { pantallaActual.value = Pantalla.LOGIN }
                BackHandler(onBack = volverAlLogin)
                RegistroScreen(onIniciarSesion = volverAlLogin)
            }

            Pantalla.RECUPERACION -> RecoverPasswordScreen(
                enlace = enlaceRecuperacion, consumirEnlace = consumirEnlace,
                onBack = { pantallaActual.value = Pantalla.LOGIN },
                onListo = {
                    pantallaActual.value = Pantalla.LOGIN
                    Toast.makeText(contexto, recursos.getString(R.string.ui_contrasena_actualizada_inicia_sesion), Toast.LENGTH_LONG).show()
                }
            )

            else -> LoginScreen(
                onIniciarSesion = { correo, contrasena ->
                    authViewModel.iniciarSesion(correo, contrasena)
                },
                onRegistrarse = {
                    if (!authViewModel.operacionEnCurso) pantallaActual.value = Pantalla.REGISTRO
                },
                onOlvideContrasena = {
                    if (!authViewModel.operacionEnCurso) pantallaActual.value = Pantalla.RECUPERACION
                },
                autenticando = authViewModel.operacionEnCurso
            )
        }
    } else {
        PantallasPrivadas(sesion, authViewModel, pantallaActual)
    }
}

// Pantallas privadas para dirigir la navegación según la sesión y el destino solicitado.
@Composable
private fun PantallasPrivadas(
    sesion: AuthViewModel.Sesion,
    authViewModel: AuthViewModel,
    pantallaActual: MutableState<Pantalla>
) {
    val contexto = LocalContext.current
    val recursos = LocalResources.current
    val usuario = sesion.usuario
    val usuarioId = sesion.usuarioId
    val generacion = sesion.generacion

    // Conserva las claves de Activity del formato anterior de confirmaciones.
    val ingresosAnteriores: ConfirmacionAnteriorViewModel = viewModel(
        key = "androidx.lifecycle.ViewModelProvider.DefaultKey:com.qori.app.viewmodel.IncomeViewModel"
    ) { ConfirmacionAnteriorViewModel(createSavedStateHandle(), esGasto = false) }
    val gastosAnteriores: ConfirmacionAnteriorViewModel = viewModel(
        key = "androidx.lifecycle.ViewModelProvider.DefaultKey:com.qori.app.viewmodel.ExpenseViewModel"
    ) { ConfirmacionAnteriorViewModel(createSavedStateHandle(), esGasto = true) }

    key(generacion) {
        val regresoMovimiento = remember { mutableStateOf(Pantalla.MOVIMIENTOS) }
        val presupuestoParaEditar = remember { mutableStateOf<PresupuestoResponse?>(null) }
        val cuentaParaEditar = remember { mutableStateOf<String?>(null) }
        val movimientoParaEditar = remember { mutableStateOf<String?>(null) }

        val apiPrivada = remember {
            RetrofitClient.apiPrivada { authViewModel.expirarSesion(generacion) }
        }
        val propietario = rememberViewModelStoreOwner(savedStateRegistryOwner = null)
        CompositionLocalProvider(LocalViewModelStoreOwner provides propietario) {
            val pendientesIngresos = remember {
                ConfirmacionesPendientes(contexto.noBackupFilesDir, usuarioId, ConfirmacionesPendientes.Tipo.INGRESO)
            }
            val pendientesGastos = remember {
                ConfirmacionesPendientes(contexto.noBackupFilesDir, usuarioId, ConfirmacionesPendientes.Tipo.GASTO)
            }
            val pendienteTransferencia = remember {
                TransferenciaPendiente(contexto.noBackupFilesDir, usuarioId)
            }
            val accountsViewModel: AccountsViewModel = viewModel {
                AccountsViewModel(AccountsRepository(apiPrivada), tieneConfirmacionPendiente = { cuentaId ->
                    ingresosAnteriores.tienePendienteDeCuenta(cuentaId) ||
                        gastosAnteriores.tienePendienteDeCuenta(cuentaId) ||
                        pendientesIngresos.leer()?.accountId.equals(cuentaId, ignoreCase = true) ||
                        pendientesGastos.leer()?.accountId.equals(cuentaId, ignoreCase = true) ||
                        pendienteTransferencia.leer()?.let {
                            it.origin.equals(cuentaId, ignoreCase = true) || it.target.equals(cuentaId, ignoreCase = true)
                        } == true
                })
            }

            val historialViewModel: HistorialViewModel = viewModel { HistorialViewModel(HistorialRepository(apiPrivada)) }

            val presupuestosViewModel: PresupuestosViewModel = viewModel {
                PresupuestosViewModel(PresupuestosRepository(apiPrivada))
            }

            // Actualiza la navegación hacia el destino seleccionado.
            fun navegar(destino: Pantalla) {
                if (!authViewModel.sesionVigente(generacion) || accountsViewModel.desactivando ||
                    historialViewModel.anulando || presupuestosViewModel.guardando
                ) return
                if (destino == Pantalla.INGRESOS || destino == Pantalla.GASTOS) {
                    if (!pantallaActual.value.esSeccionPrincipal) return
                    regresoMovimiento.value = pantallaActual.value
                }
                pantallaActual.value = destino
            }

            val token = "Bearer ${usuario.access_token}"

            val pantalla = pantallaActual.value
            val subvistaPlanificar = pantalla in setOf(Pantalla.PRESUPUESTOS, Pantalla.PRESUPUESTOS_ARCHIVADOS,
                Pantalla.METAS, Pantalla.AGENDA, Pantalla.ALERTAS, Pantalla.REPORTES)
            val pestana = when {
                pantalla.esSeccionPrincipal -> pantalla
                subvistaPlanificar -> Pantalla.PLANIFICAR
                else -> null
            }
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (pestana != null) {
                        BarraNavegacion(
                            pantalla = pestana,
                            habilitada = !authViewModel.operacionEnCurso &&
                                !accountsViewModel.desactivando && !historialViewModel.anulando &&
                                !presupuestosViewModel.guardando,
                            onSeleccionar = { destino ->
                                if (pantallaActual.value == pantalla && !authViewModel.operacionEnCurso) {
                                    navegar(destino)
                                }
                            }
                        )
                    }
                }
            ) { espacio ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(espacio)
                        .consumeWindowInsets(espacio)
                        .then(if (subvistaPlanificar) Modifier.statusBarsPadding() else Modifier)
                ) {
                    BackHandler(
                        enabled = pantalla == Pantalla.MOVIMIENTOS ||
                            pantalla == Pantalla.PLANIFICAR || pantalla == Pantalla.GRUPOS
                    ) { navegar(Pantalla.INICIO) }

                    when (pantalla) {
                        Pantalla.CUENTAS -> AccountsScreen(
                            token = token,
                            onBack = { navegar(Pantalla.INICIO) },
                            onCreate = { navegar(Pantalla.CREAR_CUENTA) },
                            onIncome = { navegar(Pantalla.INGRESOS) },
                            onCategories = { navegar(Pantalla.CATEGORIAS) },
                            accountsViewModel = accountsViewModel,
                            onEdit = { cuentaId ->
                                if (pantallaActual.value == Pantalla.CUENTAS &&
                                    !accountsViewModel.desactivando && authViewModel.sesionVigente(generacion)
                                ) {
                                    cuentaParaEditar.value = cuentaId
                                    navegar(Pantalla.EDITAR_CUENTA)
                                }
                            }
                        )

                        Pantalla.CATEGORIAS -> CategoriesScreen(
                            token = token,
                            onBack = { navegar(Pantalla.CUENTAS) },
                            categoriesViewModel = viewModel {
                                CategoriesViewModel(CategoriesRepository(apiPrivada), tienePendiente = { id ->
                                    ingresosAnteriores.tienePendienteDeCategoria(id) ||
                                        gastosAnteriores.tienePendienteDeCategoria(id) ||
                                        pendientesIngresos.leer()?.categoryId.equals(id, ignoreCase = true) ||
                                        pendientesGastos.leer()?.categoryId.equals(id, ignoreCase = true)
                                })
                            }
                        )

                        Pantalla.CREAR_CUENTA -> CreateAccountScreen(
                            token = token,
                            onBack = { navegar(Pantalla.CUENTAS) },
                            onSaved = {
                                if (authViewModel.sesionVigente(generacion)) {
                                    navegar(Pantalla.CUENTAS)
                                    Toast.makeText(contexto, recursos.getString(R.string.ui_cuenta_creada), Toast.LENGTH_SHORT).show()
                                }
                            },
                            createAccountViewModel = viewModel {
                                CreateAccountViewModel(CreateAccountRepository(apiPrivada))
                            }
                        )

                        Pantalla.EDITAR_CUENTA -> {
                            val cuentaId = cuentaParaEditar.value
                            if (cuentaId == null) {
                                LaunchedEffect(Unit) { navegar(Pantalla.CUENTAS) }
                            } else {
                                val propietarioEdicion = rememberViewModelStoreOwner(savedStateRegistryOwner = null)
                                val editAccountViewModel: EditAccountViewModel = viewModel(
                                    viewModelStoreOwner = propietarioEdicion
                                ) { EditAccountViewModel(AccountsRepository(apiPrivada), cuentaId) }
                                EditAccountScreen(
                                    token = token,
                                    onBack = { navegar(Pantalla.CUENTAS) },
                                    onSaved = {
                                        if (authViewModel.sesionVigente(generacion)) {
                                            navegar(Pantalla.CUENTAS)
                                            Toast.makeText(contexto, recursos.getString(R.string.ui_cuenta_actualizada), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    editAccountViewModel = editAccountViewModel
                                )
                            }
                        }

                        Pantalla.INGRESOS -> {
                            val incomeViewModel: IncomeViewModel = viewModel {
                                val confirmaciones = ConfirmacionesPendientes(
                                    contexto.noBackupFilesDir, usuarioId, ConfirmacionesPendientes.Tipo.INGRESO
                                )
                                IncomeViewModel(confirmaciones, ingresosAnteriores, IncomeRepository(apiPrivada))
                            }
                            IncomeScreen(
                                token = token,
                                onBack = { navegar(regresoMovimiento.value) },
                                onSaved = {
                                    if (authViewModel.sesionVigente(generacion)) {
                                        navegar(regresoMovimiento.value)
                                        Toast.makeText(contexto, recursos.getString(R.string.ui_ingreso_registrado), Toast.LENGTH_SHORT).show()
                                    }
                                },
                                incomeViewModel = incomeViewModel
                            )
                        }

                        Pantalla.GASTOS -> {
                            val expenseViewModel: ExpenseViewModel = viewModel {
                                val confirmaciones = ConfirmacionesPendientes(
                                    contexto.noBackupFilesDir, usuarioId, ConfirmacionesPendientes.Tipo.GASTO
                                )
                                ExpenseViewModel(confirmaciones, gastosAnteriores, ExpenseRepository(apiPrivada))
                            }
                            ExpenseScreen(
                                token = token,
                                onBack = { navegar(regresoMovimiento.value) },
                                onSaved = {
                                    if (authViewModel.sesionVigente(generacion)) {
                                        navegar(regresoMovimiento.value)
                                        Toast.makeText(contexto, recursos.getString(R.string.ui_gasto_registrado), Toast.LENGTH_SHORT).show()
                                    }
                                },
                                expenseViewModel = expenseViewModel
                            )
                        }

                        Pantalla.SALDOS -> BalancesScreen(
                            token = token,
                            onBack = { navegar(Pantalla.INICIO) },
                            balancesViewModel = viewModel { BalancesViewModel(BalancesRepository(apiPrivada)) }
                        )

                        Pantalla.PERFIL -> ProfileScreen(
                            token = token,
                            correo = usuario.correo,
                            onBack = { navegar(Pantalla.INICIO) },
                            onSaved = { nombre, idioma ->
                                authViewModel.actualizarPerfil(generacion, nombre, idioma)
                            },
                            profileViewModel = viewModel { ProfileViewModel(ProfileRepository(apiPrivada)) },
                            onCerrarSesion = { authViewModel.cerrarSesion(generacion) }
                        )

                        Pantalla.MOVIMIENTOS -> MovimientosScreen(
                            token = token,
                            onIngreso = { navegar(Pantalla.INGRESOS) },
                            onGasto = { navegar(Pantalla.GASTOS) },
                            onTransferir = { navegar(Pantalla.TRANSFERENCIA) },
                            historialViewModel = historialViewModel,
                            onEditar = { id ->
                                if (pantallaActual.value == Pantalla.MOVIMIENTOS && authViewModel.sesionVigente(generacion)) {
                                    movimientoParaEditar.value = id
                                    navegar(Pantalla.EDITAR_MOVIMIENTO)
                                }
                            }
                        )

                        Pantalla.TRANSFERENCIA -> {
                            val propietarioTransferencia = rememberViewModelStoreOwner(savedStateRegistryOwner = null)
                            val modelo: TransferViewModel = viewModel(
                                viewModelStoreOwner = propietarioTransferencia
                            ) { TransferViewModel(TransferRepository(apiPrivada), pendienteTransferencia) }
                            TransferScreen(
                                token = token,
                                onBack = { navegar(Pantalla.MOVIMIENTOS) },
                                onSaved = {
                                    if (authViewModel.sesionVigente(generacion)) {
                                        navegar(Pantalla.MOVIMIENTOS)
                                        Toast.makeText(contexto, recursos.getString(R.string.ui_transferencia_confirmada), Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modelo = modelo
                            )
                        }

                        Pantalla.EDITAR_MOVIMIENTO -> {
                            val id = movimientoParaEditar.value
                            if (id == null) {
                                LaunchedEffect(Unit) { navegar(Pantalla.MOVIMIENTOS) }
                            } else {
                                val propietarioCorreccion = rememberViewModelStoreOwner(savedStateRegistryOwner = null)
                                val modelo: MovementCorrectionViewModel = viewModel(
                                    viewModelStoreOwner = propietarioCorreccion
                                ) { MovementCorrectionViewModel(MovementCorrectionRepository(apiPrivada), id) }
                                EditMovementScreen(
                                    token = token,
                                    onBack = { navegar(Pantalla.MOVIMIENTOS) },
                                    onSaved = {
                                        if (authViewModel.sesionVigente(generacion)) {
                                            navegar(Pantalla.MOVIMIENTOS)
                                            Toast.makeText(contexto, recursos.getString(R.string.ui_movimiento_corregido), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modelo = modelo
                                )
                            }
                        }

                        Pantalla.PLANIFICAR -> PlanificarScreen(
                            onPresupuestos = { navegar(Pantalla.PRESUPUESTOS) },
                            onMetas = { navegar(Pantalla.METAS) },
                            onAgenda = { navegar(Pantalla.AGENDA) },
                            onAlertas = { navegar(Pantalla.ALERTAS) },
                            onReportes = { navegar(Pantalla.REPORTES) }
                        )

                        Pantalla.ALERTAS -> AlertasScreen(
                            token = token,
                            modelo = viewModel { AlertasViewModel(AlertasRepository(apiPrivada)) },
                            volver = { navegar(Pantalla.PLANIFICAR) }
                        )

                        Pantalla.REPORTES -> ReportesScreen(
                            token = token,
                            modelo = viewModel { ReportesViewModel(ReportesRepository(apiPrivada)) },
                            volver = { navegar(Pantalla.PLANIFICAR) }
                        )

                        Pantalla.AGENDA -> AgendaScreen(
                            token = token,
                            modelo = viewModel { AgendaViewModel(AgendaRepository(apiPrivada)) },
                            volver = { navegar(Pantalla.PLANIFICAR) }
                        )

                        Pantalla.METAS -> MetasScreen(
                            token = token,
                            modelo = viewModel { MetasViewModel(MetasRepository(apiPrivada)) },
                            reservas = viewModel {
                                ReservasMetaViewModel(
                                    MetasRepository(apiPrivada),
                                    ReservaMetaPendiente(contexto.noBackupFilesDir, usuarioId)
                                )
                            },
                            volver = { navegar(Pantalla.PLANIFICAR) }
                        )

                        Pantalla.PRESUPUESTOS -> {
                            PresupuestosScreen(
                                token = token, modelo = presupuestosViewModel,
                                onBack = { navegar(Pantalla.PLANIFICAR) },
                                onCrear = { navegar(Pantalla.CREAR_PRESUPUESTO) },
                                onArchivados = { navegar(Pantalla.PRESUPUESTOS_ARCHIVADOS) },
                                onEditar = { presupuesto ->
                                    if (pantallaActual.value == Pantalla.PRESUPUESTOS &&
                                        authViewModel.sesionVigente(generacion)
                                    ) {
                                        presupuestoParaEditar.value = presupuesto
                                        navegar(Pantalla.EDITAR_PRESUPUESTO)
                                    }
                                }
                            )
                        }

                        Pantalla.PRESUPUESTOS_ARCHIVADOS -> PresupuestosScreen(
                            token = token, modelo = presupuestosViewModel, archivados = true,
                            onBack = { navegar(Pantalla.PRESUPUESTOS) }
                        )

                        Pantalla.CREAR_PRESUPUESTO, Pantalla.EDITAR_PRESUPUESTO -> {
                            val edicion = pantalla == Pantalla.EDITAR_PRESUPUESTO
                            val presupuesto = if (edicion) presupuestoParaEditar.value else null
                            val volver = {
                                presupuestoParaEditar.value = null
                                navegar(Pantalla.PRESUPUESTOS)
                            }
                            if (edicion && presupuesto == null) {
                                LaunchedEffect(Unit) { volver() }
                            } else {
                                CrearPresupuestoScreen(
                                    token = token, modelo = presupuestosViewModel, presupuesto = presupuesto,
                                    onBack = volver,
                                    onGuardado = {
                                        if (authViewModel.sesionVigente(generacion)) {
                                            presupuestosViewModel.cargar(token)
                                            volver()
                                            val mensaje = recursos.getString(if (edicion) R.string.ui_presupuesto_actualizado else R.string.ui_presupuesto_creado)
                                            Toast.makeText(contexto, mensaje, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        }

                        Pantalla.GRUPOS -> GruposScreen(
                            token = token,
                            modelo = viewModel { GruposViewModel(GruposRepository(apiPrivada)) },
                            volverInicio = { navegar(Pantalla.INICIO) }
                        )

                        Pantalla.INICIO,
                        Pantalla.LOGIN,
                        Pantalla.REGISTRO,
                        Pantalla.RECUPERACION -> HomeScreen(
                            nombre = usuario.nombre,
                            correo = usuario.correo,
                            onCerrarSesion = { authViewModel.cerrarSesion(generacion) },
                            onOpenAccounts = { navegar(Pantalla.CUENTAS) },
                            onOpenProfile = { navegar(Pantalla.PERFIL) },
                            onOpenExpense = { navegar(Pantalla.GASTOS) },
                            onOpenBalances = { navegar(Pantalla.SALDOS) },
                            accionesHabilitadas = !authViewModel.operacionEnCurso,
                            indicadores = {
                                val dashboard: DashboardViewModel = viewModel {
                                    DashboardViewModel(IndicadoresRepository(apiPrivada))
                                }
                                val saldos: BalancesViewModel = viewModel(key = "saldosInicio") {
                                    BalancesViewModel(BalancesRepository(apiPrivada))
                                }
                                SaldosInicio(token, saldos)
                                IndicadoresDashboard(token, dashboard)
                            }
                        )
                    }
                }
            }
        }
    }
}
