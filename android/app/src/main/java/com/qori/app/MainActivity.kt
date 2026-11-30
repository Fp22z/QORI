package com.qori.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qori.app.ui.screens.AccountsScreen
import com.qori.app.ui.screens.BalancesScreen
import com.qori.app.ui.screens.ExpenseScreen
import com.qori.app.ui.screens.ProfileScreen
import com.qori.app.ui.screens.RecoverPasswordScreen
import com.qori.app.ui.screens.CategoriesScreen
import com.qori.app.ui.screens.IncomeScreen
import com.qori.app.ui.screens.CreateAccountScreen
import com.qori.app.ui.screens.HomeScreen
import com.qori.app.ui.screens.LoginScreen
import com.qori.app.ui.screens.RegistroScreen
import com.qori.app.ui.theme.ProyectoQoriTheme
import com.qori.app.viewmodel.AuthViewModel

class MainActivity : ComponentActivity() {

    private val pantallaActual = mutableStateOf("login")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        setContent {
            ProyectoQoriTheme {

                val authViewModel: AuthViewModel = viewModel()
                val usuario = authViewModel.usuarioActual
                val aviso = authViewModel.aviso

                LaunchedEffect(aviso) {
                    if (aviso != null) {
                        if (aviso == AuthViewModel.Aviso.SESION_CERRADA) {
                            pantallaActual.value = "login"
                        }
                        val duracion = if (aviso.breve) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
                        Toast.makeText(this@MainActivity, aviso.mensaje, duracion).show()
                        authViewModel.consumirAviso()
                    }
                }

                if (usuario != null && pantallaActual.value == "expense") {
                    // HU09 - Registrar gasto
                    ExpenseScreen(
                        token = "Bearer ${usuario.access_token}",
                        onBack = { pantallaActual.value = "home" },
                        onSaved = {
                            pantallaActual.value = "home"
                            Toast.makeText(this@MainActivity, "Gasto registrado", Toast.LENGTH_SHORT).show()
                        }
                    )
                } else if (usuario != null && pantallaActual.value == "balances") {
                    // HU10 - Consultar saldos
                    BalancesScreen(
                        token = "Bearer ${usuario.access_token}",
                        onBack = { pantallaActual.value = "home" }
                    )
                } else if (usuario != null && pantallaActual.value == "profile") {
                    // HU12 - Perfil e idioma
                    ProfileScreen(
                        token = "Bearer ${usuario.access_token}",
                        correo = usuario.correo,
                        onBack = { pantallaActual.value = "home" },
                        onSaved = { nuevoNombre ->
                            authViewModel.actualizarNombre(nuevoNombre)
                            Toast.makeText(this@MainActivity, "Perfil actualizado", Toast.LENGTH_SHORT).show()
                        }
                    )
                } else if (usuario != null && pantallaActual.value == "accounts") {
                    AccountsScreen(
                        token = "Bearer ${usuario.access_token}",
                        onBack = { pantallaActual.value = "home" },
                        onCreate = { pantallaActual.value = "createAccount" },
                        onIncome = { pantallaActual.value = "income" },
                        onCategories = { pantallaActual.value = "categories" }
                    )
                } else if (usuario != null && pantallaActual.value == "categories") {
                    CategoriesScreen(
                        token = "Bearer ${usuario.access_token}",
                        onBack = {
                            pantallaActual.value = "accounts"
                        }
                    )
                } else if (usuario != null && pantallaActual.value == "income") {
                    IncomeScreen(
                        token = "Bearer ${usuario.access_token}",
                        onBack = { pantallaActual.value = "accounts" },
                        onSaved = {
                            pantallaActual.value = "accounts"
                            Toast.makeText(this@MainActivity, "Ingreso registrado", Toast.LENGTH_SHORT).show()
                        }
                    )
                } else if (usuario != null && pantallaActual.value == "createAccount") {
                    CreateAccountScreen(
                        token = "Bearer ${usuario.access_token}",
                        onBack = { pantallaActual.value = "accounts" },
                        onSaved = {
                            pantallaActual.value = "accounts"
                            Toast.makeText(this@MainActivity, "Cuenta creada", Toast.LENGTH_SHORT).show()
                        }
                    )
                } else if (usuario != null) {

                    HomeScreen(
                        nombre = usuario.nombre,
                        correo = usuario.correo,
                        onCerrarSesion = {
                            authViewModel.cerrarSesion()
                        },
                        onOpenAccounts = { pantallaActual.value = "accounts" },
                        onOpenProfile = { pantallaActual.value = "profile" },
                        onOpenExpense = { pantallaActual.value = "expense" },
                        onOpenBalances = { pantallaActual.value = "balances" }
                    )

                } else if (pantallaActual.value == "recuperar") {
                    // HU11 - Recuperar contraseña
                    RecoverPasswordScreen(
                        onBack = { pantallaActual.value = "login" },
                        onListo = {
                            pantallaActual.value = "login"
                            Toast.makeText(this@MainActivity, "Contraseña actualizada. Inicia sesión.", Toast.LENGTH_LONG).show()
                        }
                    )
                } else if (pantallaActual.value == "registro") {

                    RegistroScreen(
                        onIniciarSesion = {
                            pantallaActual.value = "login"
                        }
                    )

                } else {

                    LoginScreen(
                        onIniciarSesion = { correo, contrasena ->
                            authViewModel.iniciarSesion(correo, contrasena)
                        },
                        onRegistrarse = {
                            pantallaActual.value = "registro"
                        },
                        onOlvideContrasena = {
                            pantallaActual.value = "recuperar"
                        }
                    )
                }
            }
        }
    }
}
