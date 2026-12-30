package com.diezapp.diezapp.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.nav.Routes

private const val CYCLE = 4200
private val ArtSize = 128.dp

/** Las dos opciones se reparten la pantalla. Sin cifras ni gráficos, a propósito. */
@Composable
fun HomeScreen() {
    val app = LocalApp.current
    // Un solo reloj: primero se mueve la de arriba y luego la de abajo.
    val time = rememberInfiniteTransition(label = "inicio")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(CYCLE, easing = LinearEasing)), label = "ciclo")
    AppScreen(Routes.HOME) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val half = maxHeight / 2
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Option(
                    "Distribución porcentual",
                    "Calcula envío, fondo local y sostenimiento",
                    "Calcular",
                    half,
                    { SplitArt({ time.value }, Modifier.size(ArtSize)) },
                ) { app.go(Routes.CALCULATOR) }
                Box(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(Diez.colors.divider),
                )
                Option(
                    "Detalle Balances",
                    "Totales y promedios de cada mes",
                    "Ver balances",
                    half - 1.dp,
                    { CalendarArt({ time.value }, Modifier.size(ArtSize)) },
                ) { app.go(Routes.MONTHLY) }
            }
        }
    }
}

/** Se puede tocar entera, pero la onda sale en el botón: es lo que dice que se toca. */
@Composable
private fun Option(
    title: String,
    subtitle: String,
    action: String,
    minHeight: Dp,
    art: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val colors = Diez.colors
    val touches = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clickable(touches, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        art()
        Spacer(Modifier.height(14.dp))
        Text(
            title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        // Con un ancho mínimo, los dos botones miden lo mismo.
        Box(
            Modifier
                .clip(CircleShape)
                .border(1.5.dp, colors.button, CircleShape)
                .indication(touches, ripple(color = colors.button))
                .widthIn(min = 168.dp)
                .heightIn(min = 46.dp)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(action, color = colors.button, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
