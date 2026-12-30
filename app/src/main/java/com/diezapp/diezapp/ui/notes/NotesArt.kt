package com.diezapp.diezapp.ui.notes

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.util.lerp
import com.diezapp.diezapp.ui.kit.ArtLine
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezColors
import com.diezapp.diezapp.ui.kit.art
import com.diezapp.diezapp.ui.kit.bump
import com.diezapp.diezapp.ui.kit.eased
import com.diezapp.diezapp.ui.kit.progress
import com.diezapp.diezapp.ui.kit.spark
import kotlin.math.sin

/** Un renglón de la hoja y el tramo del ciclo en que se escribe. */
private class Written(val from: Float, val to: Float, val path: Path) {
    val measure = PathMeasure().apply { setPath(path, false) }

    fun at(part: Float) = measure.getPosition(measure.length * part)
}

private fun scribble(end: Float, y: Float) = Path().apply {
    moveTo(76f, y)
    var x = 76f
    while (x < end) {
        cubicTo(x + 3f, y - 8f, x + 7f, y + 8f, x + 10f, y)
        x += 10f
    }
}

/*
 * Los puestos por los que pasa una hoja: ya volada, delante, en medio, detrás y aún sin asomar.
 * Con cada vuelta todas avanzan uno, así que el montón acaba igual que empezó.
 */
private val SheetX = floatArrayOf(-46f, 0f, 6f, -5f, -5f)
private val SheetY = floatArrayOf(-30f, 0f, -5f, -7f, -7f)
private val SheetTilt = floatArrayOf(-24f, -3f, 8f, -12f, -12f)
private val SheetAlpha = floatArrayOf(0f, 1f, 1f, 1f, 0f)
private val SheetCenter = Offset(100f, 104f)

private fun FloatArray.atSlot(slot: Float): Float {
    val index = (slot + 1f).toInt().coerceIn(0, size - 2)
    return lerp(this[index], this[index + 1], slot + 1f - index)
}

private val PencilRest = Offset(152f, 132f)

/** La hoja escrita sale volando y un lápiz llena la siguiente. */
@Composable
internal fun NotesArt(time: () -> Float, modifier: Modifier) {
    val colors = Diez.colors
    val lines = remember {
        listOf(
            Written(0.26f, 0.33f, Path().apply { moveTo(76f, 78f); lineTo(106f, 78f) }),
            Written(0.37f, 0.48f, scribble(126f, 97f)),
            Written(0.52f, 0.63f, scribble(126f, 114f)),
            Written(0.67f, 0.74f, scribble(106f, 131f)),
        )
    }
    val page = remember {
        Path().apply {
            moveTo(70f, 52f)
            lineTo(130f, 52f)
            quadraticTo(142f, 52f, 142f, 64f)
            lineTo(142f, 138f)
            lineTo(124f, 156f)
            lineTo(70f, 156f)
            quadraticTo(58f, 156f, 58f, 144f)
            lineTo(58f, 64f)
            quadraticTo(58f, 52f, 70f, 52f)
            close()
        }
    }
    val fold = remember {
        Path().apply {
            moveTo(142f, 138f)
            lineTo(130f, 138f)
            quadraticTo(124f, 138f, 124f, 144f)
            lineTo(124f, 156f)
        }
    }
    val nib = remember {
        Path().apply {
            moveTo(0f, 0f)
            lineTo(-6f, -14f)
            lineTo(6f, -14f)
            close()
        }
    }
    val segment = remember { Path() }

    Canvas(modifier) {
        val now = time()
        val turn = eased(now, 0.04f, 0.2f)
        val tints = listOf(colors.primary, colors.primary, colors.secondary, colors.outline, colors.outline)
        art(200f) {
            spark(now, 0.72f, Offset(34f, 64f), 0.9f, colors.chartEnvio)
            spark(now, 0.77f, Offset(166f, 38f), 0.75f, colors.chartFondo)
            spark(now, 0.82f, Offset(38f, 146f), 0.6f, colors.primary)
            for (sheet in 3 downTo 0) {
                val slot = sheet - turn
                // Se desvanece al final del vuelo, no nada más despegar.
                val alpha = SheetAlpha.atSlot(slot).let { it * (2f - it) }
                if (alpha == 0f) continue
                val index = (slot + 1f).toInt().coerceIn(0, tints.size - 2)
                val tint = lerp(tints[index], tints[index + 1], slot + 1f - index)
                translate(SheetX.atSlot(slot), SheetY.atSlot(slot)) {
                    rotate(SheetTilt.atSlot(slot), SheetCenter) {
                        drawPath(page, colors.background, alpha)
                        drawPath(page, tint, alpha, ArtLine)
                        drawPath(fold, tint, alpha, ArtLine)
                        lines.forEachIndexed { row, line ->
                            val done = when (sheet) {
                                0 -> 1f
                                1 -> progress(now, line.from, line.to)
                                else -> 0f
                            }
                            if (done == 0f) return@forEachIndexed
                            segment.rewind()
                            line.measure.getSegment(0f, line.measure.length * done, segment, true)
                            val ink = if (row == 0) colors.primary else colors.onSurfaceVariant
                            drawPath(segment, ink, alpha, if (row == 0) Heading else Ink)
                        }
                    }
                }
            }
            pencil(now, lines, nib, colors)
        }
    }
}

private val Heading = Stroke(7f, cap = StrokeCap.Round)
private val Ink = Stroke(3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** Dónde está la punta: sobre el renglón que toca, de camino al siguiente o en reposo. */
private fun tip(now: Float, lines: List<Written>): Offset {
    val row = lines.indexOfFirst { now < it.to }
    val before = if (row < 0) lines.last() else lines.getOrNull(row - 1)
    val from = before?.at(1f) ?: PencilRest
    val leaves = before?.to ?: 0.18f
    if (row < 0) return lerp(from, PencilRest, eased(now, leaves, 0.86f))
    val line = lines[row]
    if (now >= line.from) return line.at(progress(now, line.from, line.to))
    // Entre renglones, la punta se levanta del papel.
    return lerp(from, line.at(0f), eased(now, leaves, line.from)) - Offset(0f, 7f * bump(now, leaves, line.from))
}

private fun DrawScope.pencil(now: Float, lines: List<Written>, nib: Path, colors: DiezColors) {
    val writing = lines.any { now > it.from && now < it.to }
    val tip = tip(now, lines)
    val lift = 8f * bump(now, 0.02f, 0.18f)
    // La misma inclinación que la hoja de delante, para que la punta caiga en el renglón.
    rotate(SheetTilt[1], SheetCenter) {
        translate(tip.x, tip.y - lift) {
            rotate(34f + if (writing) 3f * sin(now * 150f) else 0f, Offset.Zero) {
                // Un borde del color del fondo lo separa de la hoja.
                drawPath(nib, colors.background, style = Stroke(3.6f, join = StrokeJoin.Round))
                drawRoundRect(colors.background, Offset(-7.8f, -65.8f), Size(15.6f, 53f), CornerRadius(5.5f))
                drawPath(nib, lerp(colors.chartFondo, colors.background, 0.65f))
                drawLine(colors.onSurface, Offset.Zero, Offset(0f, -3f), 3f, StrokeCap.Round)
                drawRoundRect(colors.error, Offset(-6f, -64f), Size(12f, 14f), CornerRadius(4f))
                drawRect(colors.outline, Offset(-6f, -56f), Size(12f, 5f))
                drawRect(colors.chartFondo, Offset(-6f, -51f), Size(12f, 37f))
                val shade = lerp(colors.chartFondo, colors.background, 0.35f)
                drawLine(shade, Offset(-1.5f, -51f), Offset(-1.5f, -14f), 3f)
            }
        }
    }
}
