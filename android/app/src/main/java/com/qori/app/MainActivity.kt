package com.qori.app

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.qori.app.navigation.AppNavigation
import com.qori.app.ui.theme.ProyectoQoriTheme

class MainActivity : ComponentActivity() {

    private val pedirRedLocal = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // Inicializa la actividad, configura la interfaz y restaura la sesión disponible.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        // El emulador necesita permiso para llegar al FastAPI de la PC en Android 17.
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= 37 &&
            (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        ) {
            pedirRedLocal.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }

        setContent {
            ProyectoQoriTheme {
                AppNavigation()
            }
        }
    }
}
