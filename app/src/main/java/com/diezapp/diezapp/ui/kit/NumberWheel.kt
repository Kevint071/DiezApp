package com.diezapp.diezapp.ui.kit

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

val WheelRowHeight = 40.dp
val WheelWidth = 72.dp

/** Filas a cada lado del número elegido. */
private const val SIDE_ROWS = 2

/** Vueltas de sobra para que una rueda sin fin no llegue nunca al borde. */
private const val LAPS = 1_000

/**
 * Una rueda de tragamonedas con los números de 0 a [count] - 1; con [loop], tras el último vuelve el 0.
 * La franja del centro la pone quien la usa, para que cruce varias ruedas. El tamaño es fijo porque `DiezDialog` mide su contenido, y una lista perezosa no se deja medir.
 */
@Composable
fun NumberWheel(
    label: String,
    count: Int,
    initial: Int,
    loop: Boolean = true,
    onChange: (Int) -> Unit,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val state = rememberLazyListState(if (loop) LAPS / 2 * count + initial else initial)
    val rowPx = with(density) { WheelRowHeight.toPx() }
    val centered by remember(rowPx) {
        derivedStateOf {
            state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > rowPx / 2) 1 else 0
        }
    }
    val changed by rememberUpdatedState(onChange)
    LaunchedEffect(rowPx) {
        snapshotFlow { centered }.drop(1).collect {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            changed(it % count)
        }
    }

    LazyColumn(
        // Para TalkBack es un control deslizante, no una lista de números sueltos.
        Modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = "${centered % count}"
            progressBarRangeInfo = ProgressBarRangeInfo((centered % count).toFloat(), 0f..count - 1f, count - 2)
            setProgress { target ->
                val value = target.roundToInt().coerceIn(0, count - 1)
                scope.launch { state.scrollToItem(centered - centered % count + value) }
                true
            }
        }.size(WheelWidth, WheelRowHeight * (2 * SIDE_ROWS + 1)),
        state,
        // Con este margen también el primero y el último llegan al centro.
        PaddingValues(vertical = WheelRowHeight * SIDE_ROWS),
        flingBehavior = rememberSnapFlingBehavior(state),
    ) {
        items(if (loop) LAPS * count else count) { index ->
            Box(
                Modifier.fillMaxWidth().height(WheelRowHeight).graphicsLayer {
                    val offset = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.offset ?: 0
                    // En filas desde el centro: al alejarse se curva y se desvanece, como un tambor.
                    val distance = offset / rowPx
                    rotationX = (distance * -20f).coerceIn(-60f, 60f)
                    alpha = (1f - abs(distance) * 0.42f).coerceAtLeast(0f)
                    scaleX = (1f - abs(distance) * 0.14f).coerceAtLeast(0.5f)
                    scaleY = scaleX
                },
                contentAlignment = Alignment.Center,
            ) {
                // En dp: el número tiene que caber en su fila con cualquier tamaño de letra.
                Text(
                    "${index % count}",
                    color = Diez.colors.onSurface,
                    fontSize = with(density) { 18.dp.toSp() },
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}
