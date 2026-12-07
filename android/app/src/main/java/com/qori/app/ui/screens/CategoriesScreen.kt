package com.qori.app.ui.screens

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

@Composable
fun CategoriesScreen(
    token: String,
    onBack: () -> Unit,
    categoriesViewModel: CategoriesViewModel
) {
    val type = categoriesViewModel.type
    val categories = categoriesViewModel.categories
    val error = categoriesViewModel.error
    val ocupado = categoriesViewModel.ocupado
    val aviso = categoriesViewModel.aviso
    val errorOperacion = categoriesViewModel.errorOperacion
    val lista = rememberLazyListState()
    var formularioAbierto by remember { mutableStateOf(false) }
    var categoriaEditada by remember { mutableStateOf<ManagedCategory?>(null) }
    var nombre by remember { mutableStateOf("") }
    var categoriaParaDesactivar by remember { mutableStateOf<ManagedCategory?>(null) }

    val volver = { if (!categoriesViewModel.ocupado) onBack() }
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
            title = { Text(if (categoriaEditada == null) "Crear categoría" else "Editar categoría") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (type == "INCOME") "Tipo: Ingreso" else "Tipo: Gasto")
                    OutlinedTextField(
                        value = nombre,
                        onValueChange = { nombre = it },
                        label = { Text("Nombre") },
                        singleLine = true,
                        enabled = !ocupado,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorOperacion != null) Text(errorOperacion, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { categoriesViewModel.guardar(token, nombre, categoriaEditada?.id) },
                    enabled = !ocupado
                ) { Text(if (ocupado) "Guardando…" else "Guardar") }
            },
            dismissButton = { TextButton(onClick = cancelar, enabled = !ocupado) { Text("Cancelar") } }
        )
    }

    categoriaParaDesactivar?.let { categoria ->
        AlertDialog(
            onDismissRequest = { categoriaParaDesactivar = null },
            title = { Text("Desactivar categoría") },
            text = {
                Text("La categoría «${categoria.name}» dejará de aparecer al registrar movimientos. " +
                    "Se mantendrá en el historial.")
            },
            confirmButton = {
                TextButton(onClick = {
                    categoriaParaDesactivar = null
                    categoriesViewModel.desactivar(token, categoria.id)
                }) { Text("Desactivar") }
            },
            dismissButton = {
                TextButton(onClick = { categoriaParaDesactivar = null }) { Text("Cancelar") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        state = lista,
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { TextButton(onClick = volver, enabled = !ocupado) { Text("Volver") } }
        item { Text("Categorías", style = MaterialTheme.typography.headlineSmall) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == "INCOME",
                    onClick = { categoriesViewModel.cambiarTipo(token, "INCOME") },
                    enabled = !ocupado,
                    label = { Text("Ingresos") }
                )
                FilterChip(
                    selected = type == "EXPENSE",
                    onClick = { categoriesViewModel.cambiarTipo(token, "EXPENSE") },
                    enabled = !ocupado,
                    label = { Text("Gastos") }
                )
            }
        }
        item {
            Button(onClick = { abrirFormulario(null) }, enabled = !ocupado && categories != null) {
                Text("Nueva categoría")
            }
        }
        if (aviso != null) item { Text(aviso) }
        if (!formularioAbierto && errorOperacion != null) {
            item { Text(errorOperacion, color = MaterialTheme.colorScheme.error) }
        }
        if (ocupado && !formularioAbierto) item { CircularProgressIndicator() }

        when {
            error != null -> item {
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { categoriesViewModel.cargarCategorias(token) }, enabled = !ocupado) {
                    Text("Reintentar")
                }
            }
            categories == null -> item { CircularProgressIndicator() }
            categories.isEmpty() -> item { Text("No hay categorías para este tipo.") }
            else -> items(categories, key = { it.id }) { categoria ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(categoria.name, style = MaterialTheme.typography.titleMedium)
                        when {
                            categoria.isSystem -> Text("Del sistema")
                            !categoria.esEditable -> Text("Desactivada")
                            else -> {
                                TextButton(onClick = { abrirFormulario(categoria) }, enabled = !ocupado) {
                                    Text("Editar")
                                }
                                TextButton(onClick = {
                                    categoriesViewModel.limpiarMensajes()
                                    categoriaParaDesactivar = categoria
                                }, enabled = !ocupado) { Text("Desactivar") }
                            }
                        }
                    }
                }
            }
        }
        if (categories != null) item {
            TextButton(onClick = { categoriesViewModel.cargarCategorias(token) }, enabled = !ocupado) {
                Text("Actualizar")
            }
        }
    }
}
