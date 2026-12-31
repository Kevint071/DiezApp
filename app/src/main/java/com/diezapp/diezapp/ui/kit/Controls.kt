package com.diezapp.diezapp.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** `ink=True` de Flet: la onda recortada a la forma, con su color. */
@Composable
fun Modifier.ink(
    color: Color,
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier = clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = ripple(color = color),
    enabled = enabled,
    role = role,
    onClick = onClick,
)

/** `ft.FilledButton`: 40 de alto salvo que [modifier] diga otra cosa; radio 20 es la píldora. */
@Composable
fun DiezButton(
    onClick: () -> Unit,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    radius: Dp = 20.dp,
    enabled: Boolean = true,
    elevation: Dp = 0.dp,
    horizontal: Dp = 24.dp,
    body: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Row(
        modifier
            .shadow(elevation, shape)
            .clip(shape)
            .background(container)
            .ink(content, enabled = enabled, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = horizontal),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides content,
            androidx.compose.material3.LocalTextStyle provides
                BaseTextStyle.copy(color = content, fontWeight = FontWeight.Medium),
        ) { body() }
    }
}

/** `ft.IconButton`: ocupa [size] (48 sin ancho explícito, como en Flutter) y la onda es redonda. */
@Composable
fun DiezIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = Diez.colors.onSurfaceVariant,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .ink(tint, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, Modifier.size(iconSize), tint = tint)
    }
}

/** La página normal: la línea de la cabecera y debajo una columna que se desplaza. */
@Composable
fun ScrollPage(
    top: Dp = 0.dp,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Column(modifier.padding(top = top)) {
        ScrollDivider(scroll)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), content = content)
    }
}

/** El vacío de una pantalla: dibujo, título y explicación, algo por encima del centro; con [action], menos. */
@Composable
fun EmptyState(
    title: String,
    message: String? = null,
    action: (@Composable () -> Unit)? = null,
    art: @Composable () -> Unit,
) {
    Column(
        // Si no cabe, como en horizontal, se desplaza.
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.aligned(BiasAlignment.Vertical(if (action == null) -0.3f else -0.22f)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        art()
        Spacer(Modifier.height(20.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(message, color = Diez.colors.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}
