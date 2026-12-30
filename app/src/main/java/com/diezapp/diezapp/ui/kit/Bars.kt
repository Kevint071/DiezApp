package com.diezapp.diezapp.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.R

val NavigationBarHeight = 80.dp

class BottomTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

val Tabs = listOf(
    BottomTab("Inicio", Icons.Outlined.Home, Icons.Rounded.Home),
    BottomTab("Historial", Icons.Outlined.History, Icons.Rounded.History),
    BottomTab("Exportar", Icons.Outlined.PictureAsPdf, Icons.Rounded.PictureAsPdf),
    BottomTab("Notas", Icons.AutoMirrored.Outlined.StickyNote2, Icons.AutoMirrored.Rounded.StickyNote2),
    BottomTab("Ajustes", Icons.Outlined.Settings, Icons.Rounded.Settings),
)

/**
 * La página entera: barra superior, contenido y, en las 5 raíces, la barra inferior ([bottomBar]).
 * Como en Flutter, el teclado encoge el contenido pero no sube la barra inferior.
 */
@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    /** La barra de las pantallas de conflictos: título pegado a la flecha y algo menor. */
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    val navigationInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val below = navigationInset + if (bottomBar != null) NavigationBarHeight else 0.dp
    Column(
        Modifier
            .fillMaxSize()
            .background(Diez.colors.background)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
    ) {
        TopBar(title, onBack, compact, actions)
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .consumeWindowInsets(PaddingValues(bottom = below))
                .imePadding(),
        ) { content() }
        Box(Modifier.navigationBarsPadding()) { bottomBar?.invoke() }
    }
}

@Composable
private fun TopBar(
    title: String,
    onBack: (() -> Unit)?,
    compact: Boolean,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Box(
                Modifier.size(40.dp).clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onBack).padding(start = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                // 24 de icono empezando en 14: se sale de la caja de 40, igual que en Flet.
                Icon(
                    painterResource(R.drawable.chevron_left),
                    contentDescription = "Atrás",
                    Modifier.size(24.dp),
                    tint = Diez.colors.onSurface,
                )
            }
        }
        Text(
            title,
            Modifier.weight(1f).padding(start = if (compact) 0.dp else 16.dp, end = 16.dp),
            color = Diez.colors.onSurface,
            fontSize = if (compact) 17.sp else 18.sp,
            fontWeight = if (compact) FontWeight.Bold else FontWeight.SemiBold,
            // El título del AppBar de Flutter no lleva el 0,25 del texto corriente.
            letterSpacing = 0.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

/**
 * Barra de 5 pestañas sin etiquetas. Cada pantalla trae la suya, así que [previous] dice desde
 * cuál se venía para animar el indicador.
 */
@Composable
fun BottomBar(selected: Int, previous: Int, tabs: List<BottomTab> = Tabs, onSelect: (Int) -> Unit) {
    val colors = Diez.colors
    // El indicador sale de donde estaba, se haya cambiado de pantalla o solo de selección.
    var last by remember { mutableIntStateOf(previous) }
    val from = remember(selected) { last }
    val progress = remember(selected) { Animatable(if (from == selected) 1f else 0f) }
    LaunchedEffect(selected) {
        last = selected
        progress.animateTo(1f, tween(180))
    }
    Row(Modifier.fillMaxWidth().height(NavigationBarHeight)) {
        tabs.forEachIndexed { index, tab ->
            val isSelected = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(NavigationBarHeight)
                    .selectable(
                        selected = isSelected,
                        interactionSource = null,
                        indication = null,
                        role = Role.Tab,
                    ) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(64.dp)
                        .height(32.dp)
                        .graphicsLayer {
                            val shown = when (index) {
                                selected -> progress.value
                                from -> 1f - progress.value
                                else -> 0f
                            }
                            alpha = shown
                            scaleX = 0.4f + 0.6f * shown
                        }
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.navigationIndicator),
                )
                Icon(
                    if (isSelected) tab.selectedIcon else tab.icon,
                    contentDescription = tab.label,
                    Modifier.size(24.dp),
                    tint = if (isSelected) colors.navigationSelectedIcon else colors.onSurfaceVariant,
                )
            }
        }
    }
}
