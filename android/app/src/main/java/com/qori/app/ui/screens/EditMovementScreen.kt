package com.qori.app.ui.screens

import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qori.app.viewmodel.MovementCorrectionViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// Compone la pantalla de edición de movimientos con el estado disponible y conecta las acciones del usuario.
@Composable
internal fun EditMovementScreen(
    token: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modelo: MovementCorrectionViewModel
) {
    val movimiento = modelo.movimiento
    val ocupado = modelo.guardando || modelo.guardado
    val cancelar = { if (!modelo.guardando && !modelo.guardado) onBack() }

    LaunchedEffect(token) { modelo.cargar(token) }
    LaunchedEffect(modelo.guardado) { if (modelo.guardado) onSaved() }
    BackHandler(onBack = cancelar)

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.ui_editar_movimiento), style = MaterialTheme.typography.headlineSmall)
        if (modelo.cargando) CircularProgressIndicator()
        modelo.error?.let { Text(mensajeQori(it), color = MaterialTheme.colorScheme.error) }
        if (movimiento != null) {
            val contexto = LocalContext.current
            var importe by remember(movimiento.id) { mutableStateOf(movimiento.amount.toPlainString()) }
            var fecha by remember(movimiento.id) { mutableStateOf(LocalDate.parse(movimiento.occurredOn)) }
            var categoriaId by remember(movimiento.id) { mutableStateOf(movimiento.categoryId) }
            var menu by remember { mutableStateOf(false) }
            var confirmar by remember { mutableStateOf(false) }
            var selectorFecha by remember { mutableStateOf<DatePickerDialog?>(null) }
            DisposableEffect(Unit) { onDispose { selectorFecha?.dismiss() } }
            val categoriaActiva = modelo.categorias.firstOrNull { it.id == categoriaId }

            Text(if (movimiento.type == "INCOME") stringResource(R.string.ui_ingreso) else stringResource(R.string.ui_gasto))
            Text(stringResource(R.string.movement_account_value, movimiento.account.name, movimiento.account.currency))
            OutlinedTextField(
                value = importe,
                onValueChange = { importe = it },
                label = { Text(stringResource(R.string.ui_importe)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                enabled = !ocupado,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(enabled = !ocupado, onClick = {
                selectorFecha = DatePickerDialog(
                    contexto, { _, anio, mes, dia -> fecha = LocalDate.of(anio, mes + 1, dia) },
                    fecha.year, fecha.monthValue - 1, fecha.dayOfMonth
                ).also { it.show() }
            }) {
                Text(stringResource(R.string.movement_date_value, fecha.format(DateTimeFormatter.ofPattern("dd/MM/uuuu"))))
            }
            Box {
                OutlinedButton(enabled = !ocupado && modelo.categorias.isNotEmpty(), onClick = { menu = true }) {
                    Text(categoriaActiva?.name ?: movimiento.category ?: stringResource(R.string.ui_elegir_categoria))
                }
                DropdownMenu(expanded = menu && !ocupado, onDismissRequest = { menu = false }) {
                    modelo.categorias.forEach { categoria ->
                        DropdownMenuItem(text = { Text(categoria.name) }, onClick = {
                            categoriaId = categoria.id
                            menu = false
                        })
                    }
                }
            }
            if (categoriaActiva == null) {
                Text(stringResource(R.string.ui_selecciona_una_categoria_activa_para_guardar))
            }
            Button(enabled = !ocupado && categoriaActiva != null, onClick = { confirmar = true }) {
                Text(if (ocupado) stringResource(R.string.profile_saving) else stringResource(R.string.profile_save))
            }
            if (modelo.error != null) {
                TextButton(enabled = !ocupado, onClick = { modelo.cargar(token) }) {
                    Text(stringResource(R.string.ui_volver_a_cargar_el_movimiento))
                }
            }
            if (confirmar) {
                AlertDialog(
                    onDismissRequest = { confirmar = false },
                    title = { Text(stringResource(R.string.ui_guardar_correccion)) },
                    text = { Text(stringResource(R.string.ui_se_actualizara_el_movimiento_y_el_saldo_se_calcu)) },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmar = false
                            modelo.guardar(token, importe, fecha, categoriaId)
                        }) { Text(stringResource(R.string.ui_confirmar)) }
                    },
                    dismissButton = { TextButton(onClick = { confirmar = false }) { Text(stringResource(R.string.profile_back)) } }
                )
            }
        } else if (!modelo.cargando && modelo.error != null) {
            TextButton(onClick = { modelo.cargar(token) }) { Text(stringResource(R.string.common_retry)) }
        }
        TextButton(enabled = !ocupado, onClick = cancelar) { Text(stringResource(R.string.ui_cancelar)) }
    }
}
