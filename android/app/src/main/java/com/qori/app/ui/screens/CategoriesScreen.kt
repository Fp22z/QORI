package com.qori.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qori.app.viewmodel.CategoriesViewModel

@Composable
fun CategoriesScreen(
    token: String,
    onBack: () -> Unit,
    categoriesViewModel: CategoriesViewModel = viewModel()
) {
    val type = categoriesViewModel.type
    val categories = categoriesViewModel.categories
    val error = categoriesViewModel.error

    BackHandler(onBack = onBack)

    LaunchedEffect(token) {
        categoriesViewModel.cargarCategorias(token)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            TextButton(onClick = onBack) {
                Text("Volver")
            }
        }

        item {
            Text(
                "Categorías",
                style = MaterialTheme.typography.headlineSmall
            )
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = type == "INCOME",
                    onClick = {
                        categoriesViewModel.cambiarTipo(token, "INCOME")
                    },
                    label = { Text("Ingresos") }
                )

                FilterChip(
                    selected = type == "EXPENSE",
                    onClick = {
                        categoriesViewModel.cambiarTipo(token, "EXPENSE")
                    },
                    label = { Text("Gastos") }
                )
            }
        }

        when {
            error.isNotEmpty() -> item {
                Text(
                    error,
                    color = MaterialTheme.colorScheme.error
                )

                TextButton(
                    onClick = {
                        categoriesViewModel.reintentar(token)
                    }
                ) {
                    Text("Reintentar")
                }
            }

            categories == null -> item {
                CircularProgressIndicator()
            }

            categories.isEmpty() -> item {
                Text("No hay categorías para este tipo.")
            }

            else -> items(
                categories,
                key = { it.id }
            ) { category ->
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        category.name,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}