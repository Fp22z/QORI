package com.qori.app.ui.screens

import com.qori.app.ui.mensajeQori
import androidx.compose.ui.res.stringResource
import com.qori.app.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qori.app.data.model.ManagedCategory
import com.qori.app.viewmodel.CategoriesViewModel

// Compone la pantalla de categorías con el estado disponible y conecta las acciones del usuario.
@Composable
fun CategoriesScreen(
    token: String,
    onBack: () -> Unit,
    categoriesViewModel: CategoriesViewModel
) {
    val type = categoriesViewModel.type
    var archivadas by remember { mutableStateOf(false) }
    val categories = categoriesViewModel.categories?.filter { (it.status == "ARCHIVED") == archivadas }
    val error = categoriesViewModel.error
    val ocupado = categoriesViewModel.ocupado
    val aviso = categoriesViewModel.aviso
    val errorOperacion = categoriesViewModel.errorOperacion
    val lista = rememberLazyListState()
    var formularioAbierto by remember { mutableStateOf(false) }
    var categoriaEditada by remember { mutableStateOf<ManagedCategory?>(null) }
    var nombre by remember { mutableStateOf("") }
    var categoriaParaDesactivar by remember { mutableStateOf<ManagedCategory?>(null) }

    val volver = {
        if (!categoriesViewModel.ocupado) {
            if (archivadas) {
                categoriesViewModel.limpiarMensajes()
                archivadas = false
            } else onBack()
        }
    }
    BackHandler(onBack = volver)

    LaunchedEffect(token) {
        categoriesViewModel.limpiarMensajes()
        categoriesViewModel.cargarCategorias(token)
    }
    LaunchedEffect(categoriesViewModel.cerrarFormulario) {
        if (categoriesViewModel.cerrarFormulario) {
            formularioAbierto = false
            categoriesViewModel.consumirGuardado()
        }
    }
    LaunchedEffect(aviso, errorOperacion, formularioAbierto) {
        if (!formularioAbierto && (aviso != null || errorOperacion != null)) lista.scrollToItem(0)
    }

    // Abre el formulario de categoría con los datos existentes o en modo de creación.
    fun abrirFormulario(categoria: ManagedCategory?) {
        categoriesViewModel.limpiarMensajes()
        categoriaEditada = categoria
        nombre = categoria?.name.orEmpty()
        formularioAbierto = true
    }

    if (formularioAbierto) {
        val cancelar = {
            if (!categoriesViewModel.ocupado) {
                formularioAbierto = false
                categoriesViewModel.limpiarMensajes()
            }
        }
        AlertDialog(
            onDismissRequest = cancelar,
            title = { Text(if (categoriaEditada == null) stringResource(R.string.ui_crear_categoria) else stringResource(R.string.ui_editar_categoria)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (type == "INCOME") stringResource(R.string.ui_tipo_ingreso) else stringResource(R.string.ui_tipo_gasto))
                    OutlinedTextField(
                        value = nombre,
                        onValueChange = { nombre = it },
                        label = { Text(stringResource(R.string.profile_name)) },
                        singleLine = true,
                        enabled = !ocupado,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorOperacion != null) Text(mensajeQori(errorOperacion), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { categoriesViewModel.guardar(token, nombre, categoriaEditada?.id) },
                    enabled = !ocupado
                ) { Text(if (ocupado) stringResource(R.string.profile_saving) else stringResource(R.string.ui_guardar)) }
            },
            dismissButton = { TextButton(onClick = cancelar, enabled = !ocupado) { Text(stringResource(R.string.ui_cancelar)) } }
        )
    }

    categoriaParaDesactivar?.let { categoria ->
        AlertDialog(
            onDismissRequest = { categoriaParaDesactivar = null },
            title = { Text(stringResource(if (archivadas) R.string.category_restore else R.string.ui_desactivar_categoria)) },
            text = {
                Text(if (archivadas) stringResource(R.string.category_restore_notice, categoria.name)
                    else stringResource(R.string.category_deactivate_notice, categoria.name) + " " +
                        stringResource(R.string.ui_se_mantendra_en_el_historial))
            },
            confirmButton = {
                TextButton(onClick = {
                    categoriaParaDesactivar = null
                    if (archivadas) categoriesViewModel.restaurar(token, categoria.id)
                    else categoriesViewModel.desactivar(token, categoria.id)
                }) { Text(stringResource(if (archivadas) R.string.category_restore else R.string.ui_desactivar)) }
            },
            dismissButton = {
                TextButton(onClick = { categoriaParaDesactivar = null }) { Text(stringResource(R.string.ui_cancelar)) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        state = lista,
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { TextButton(onClick = volver, enabled = !ocupado) { Text(stringResource(R.string.profile_back)) } }
        item { Text(stringResource(if (archivadas) R.string.category_archived_title else R.string.ui_categorias), style = MaterialTheme.typography.headlineSmall) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == "INCOME",
                    onClick = { categoriesViewModel.cambiarTipo(token, "INCOME") },
                    enabled = !ocupado,
                    label = { Text(stringResource(R.string.ui_ingresos)) }
                )
                FilterChip(
                    selected = type == "EXPENSE",
                    onClick = { categoriesViewModel.cambiarTipo(token, "EXPENSE") },
                    enabled = !ocupado,
                    label = { Text(stringResource(R.string.ui_gastos)) }
                )
            }
        }
        if (!archivadas) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { abrirFormulario(null) }, enabled = !ocupado && categories != null,
                    modifier = Modifier.weight(1f)) { Text(stringResource(R.string.ui_nueva_categoria)) }
                OutlinedButton(onClick = { categoriesViewModel.limpiarMensajes(); archivadas = true },
                    enabled = !ocupado) { Text(stringResource(R.string.category_archived)) }
            }
        }
        if (aviso != null) item { Text(mensajeQori(aviso)) }
        if (!formularioAbierto && errorOperacion != null) {
            item { Text(mensajeQori(errorOperacion), color = MaterialTheme.colorScheme.error) }
        }
        if (ocupado && !formularioAbierto) item { CircularProgressIndicator() }

        when {
            error != null -> item {
                Text(mensajeQori(error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { categoriesViewModel.cargarCategorias(token) }, enabled = !ocupado) {
                    Text(stringResource(R.string.common_retry))
                }
            }
            categories == null -> item { CircularProgressIndicator() }
            categories.isEmpty() -> item { Text(stringResource(if (archivadas) R.string.category_archived_empty else R.string.ui_no_hay_categorias_para_este_tipo)) }
            else -> items(categories, key = { it.id }) { categoria ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(categoria.name, style = MaterialTheme.typography.titleMedium)
                        when {
                            categoria.isSystem -> Text(stringResource(R.string.ui_del_sistema))
                            archivadas -> {
                                Text(stringResource(R.string.ui_desactivada))
                                TextButton(onClick = {
                                    categoriesViewModel.limpiarMensajes()
                                    categoriaParaDesactivar = categoria
                                }, enabled = !ocupado) { Text(stringResource(R.string.category_restore)) }
                            }
                            else -> {
                                TextButton(onClick = { abrirFormulario(categoria) }, enabled = !ocupado) {
                                    Text(stringResource(R.string.ui_editar))
                                }
                                TextButton(onClick = {
                                    categoriesViewModel.limpiarMensajes()
                                    categoriaParaDesactivar = categoria
                                }, enabled = !ocupado) { Text(stringResource(R.string.ui_desactivar)) }
                            }
                        }
                    }
                }
            }
        }
        if (categories != null) item {
            TextButton(onClick = { categoriesViewModel.cargarCategorias(token) }, enabled = !ocupado) {
                Text(stringResource(R.string.ui_actualizar))
            }
        }
    }
}
