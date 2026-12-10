package com.qori.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

internal val LocalMensajesQori = staticCompositionLocalOf<Map<String, String>> { emptyMap() }

@Composable
internal fun mensajeQori(mensaje: String): String =
    LocalMensajesQori.current[mensaje] ?: mensaje
