package com.diezapp.diezapp.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun pageCount(total: Int, size: Int): Int = maxOf(1, (total + size - 1) / size)

/**
 * La barra fija «‹ Página N de M ›» bajo una lista paginada. [index] empieza en 0; [start] y
 * [shown] describen lo visible. Con una sola página no aparece.
 */
@Composable
fun Pager(index: Int, pages: Int, start: Int, shown: Int, total: Int, onGo: (delta: Int) -> Unit) {
    if (pages <= 1) return
    val colors = Diez.colors
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavButton(Icons.Rounded.ChevronLeft, "Página anterior", index > 0) { onGo(-1) }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Página ${index + 1} de $pages", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("${start + 1}–${start + shown} de $total", color = colors.onSurfaceVariant, fontSize = 11.sp)
            }
            NavButton(Icons.Rounded.ChevronRight, "Página siguiente", index < pages - 1) { onGo(1) }
        }
    }
}

@Composable
private fun NavButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    // Deshabilitado se ve plano, no como un botón lleno: no depende solo del color.
    val background by animateColorAsState(
        if (enabled) colors.primary else colors.divider,
        tween(140, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)),
        label = "pager",
    )
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            Modifier.size(22.dp),
            tint = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}
