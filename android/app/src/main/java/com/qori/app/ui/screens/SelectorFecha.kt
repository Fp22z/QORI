package com.qori.app.ui.screens

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import java.time.LocalDate

internal class SelectorFecha(private val abrir: (LocalDate, LocalDate?, LocalDate?, (LocalDate) -> Unit) -> Unit) {
    operator fun invoke(fecha: LocalDate, onConfirmar: (LocalDate) -> Unit) = abrir(fecha, null, null, onConfirmar)

    operator fun invoke(fecha: LocalDate, minimo: LocalDate, maximo: LocalDate, onConfirmar: (LocalDate) -> Unit) =
        abrir(fecha.coerceIn(minimo, maximo), minimo, maximo, onConfirmar)
}

@Composable
internal fun rememberSelectorFecha(): SelectorFecha {
    val contextoVista = LocalView.current.context
    val actividad = remember(contextoVista) {
        generateSequence<Context>(contextoVista) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
    }
    val idiomas = LocalResources.current.configuration.locales
    var dialogo by remember(actividad, idiomas) { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(actividad, idiomas) { onDispose { dialogo?.dismiss() } }

    return SelectorFecha abrir@{ fecha, minimo, maximo, onConfirmar ->
        if (actividad == null || actividad.isFinishing || actividad.isDestroyed ||
            dialogo?.isShowing == true
        ) return@abrir

        // El contexto de la ventana debe conservar la Activity aunque cambie el idioma.
        val contextoDialogo = ContextThemeWrapper(actividad, actividad.theme).apply {
            applyOverrideConfiguration(Configuration().apply { setLocales(idiomas) })
        }
        dialogo = DatePickerDialog(
            contextoDialogo,
            { _, anio, mes, dia -> onConfirmar(LocalDate.of(anio, mes + 1, dia)) },
            fecha.year, fecha.monthValue - 1, fecha.dayOfMonth
        ).apply {
            val zona = java.time.ZoneId.systemDefault()
            minimo?.let { datePicker.minDate = it.atStartOfDay(zona).toInstant().toEpochMilli() }
            maximo?.let { datePicker.maxDate = it.atStartOfDay(zona).toInstant().toEpochMilli() }
            setOnDismissListener { dialogo = null }
            show()
        }
    }
}
