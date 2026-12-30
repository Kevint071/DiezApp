package com.diezapp.diezapp.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.domain.formatCurrency

/**
 * El mes y su total. Se queda fija mientras pasan sus filas: por eso lleva el fondo de la página,
 * y [modifier] va encima de él.
 */
@Composable
fun MonthHeader(title: String, count: Int, total: Double, totalLabel: String, modifier: Modifier = Modifier) {
    val colors = Diez.colors
    Row(
        Modifier.fillMaxWidth()
            .background(colors.background)
            .then(modifier)
            .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                "$count ${if (count == 1) "cálculo" else "cálculos"}",
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(formatCurrency(total), color = colors.button, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(totalLabel, color = colors.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}
