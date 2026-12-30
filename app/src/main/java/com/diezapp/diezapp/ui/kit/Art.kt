package com.diezapp.diezapp.ui.kit

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.sin

/*
 * Lo común de los dibujos animados. `time` va de 0 a 1 y se lee solo al pintar. En 0 y en 1 están en
 * reposo: el ciclo no da saltos, y con las animaciones del sistema quitadas quedan enteros.
 */
internal val ArtLine = Stroke(4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)

internal fun progress(time: Float, from: Float, to: Float) = ((time - from) / (to - from)).coerceIn(0f, 1f)

/** [progress], pero arrancando y frenando con suavidad. */
internal fun eased(time: Float, from: Float, to: Float) = FastOutSlowInEasing.transform(progress(time, from, to))

/** Sube y vuelve a 0 entre [from] y [to]. */
internal fun bump(time: Float, from: Float, to: Float) = sin(PI * progress(time, from, to)).toFloat()

/** Un lienzo cuadrado de [side] unidades, mida lo que mida en pantalla. */
internal fun DrawScope.art(side: Float, draw: DrawScope.() -> Unit) =
    scale(size.minDimension / side, Offset.Zero, draw)

/** El reloj de un dibujo: una vuelta cada [millis]. */
@Composable
internal fun artClock(millis: Int): () -> Float {
    val time by rememberInfiniteTransition(label = "dibujo")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing)), label = "ciclo")
    return { time }
}

private val Spark = Path().apply {
    moveTo(0f, -10f)
    quadraticTo(1.5f, -1.5f, 10f, 0f)
    quadraticTo(1.5f, 1.5f, 0f, 10f)
    quadraticTo(-1.5f, 1.5f, -10f, 0f)
    quadraticTo(-1.5f, -1.5f, 0f, -10f)
    close()
}

/** Un destello que crece y da un cuarto de vuelta a partir de [from]; con cuatro puntas, acaba como empezó. */
internal fun DrawScope.spark(time: Float, from: Float, center: Offset, scale: Float, color: Color) {
    translate(center.x, center.y) {
        rotate(90f * eased(time, from, from + 0.16f), Offset.Zero) {
            scale(scale * (0.7f + 0.8f * bump(time, from, from + 0.16f)), Offset.Zero) { drawPath(Spark, color) }
        }
    }
}
