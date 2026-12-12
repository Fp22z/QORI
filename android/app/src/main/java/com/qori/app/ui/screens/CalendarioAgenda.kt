package com.qori.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

// Calendario agenda y presenta la información en el componente de interfaz.
@Composable
internal fun CalendarioAgenda(
    mes: YearMonth, diasConMovimientos: Set<Int>, seleccionado: Int?, idioma: Locale, elegir: (Int) -> Unit
) {
    val diasSemana = DayOfWeek.entries
    val inicio = mes.atDay(1).dayOfWeek.value - 1
    val semanas = (inicio + mes.lengthOfMonth() + 6) / 7
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth()) {
            diasSemana.forEach {
                Text(
                    it.getDisplayName(TextStyle.SHORT, idioma),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        repeat(semanas) { semana ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(7) { columna ->
                    val dia = semana * 7 + columna - inicio + 1
                    if (dia in 1..mes.lengthOfMonth()) {
                        val color = when {
                            dia == seleccionado -> MaterialTheme.colorScheme.primaryContainer
                            dia in diasConMovimientos -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surface
                        }
                        Surface(
                            color = color,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.weight(1f).selectable(
                                selected = dia == seleccionado, role = Role.Button, onClick = { elegir(dia) }
                            )
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(dia.toString(), Modifier.padding(vertical = 6.dp))
                            }
                        }
                    } else {
                        Text("", Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
