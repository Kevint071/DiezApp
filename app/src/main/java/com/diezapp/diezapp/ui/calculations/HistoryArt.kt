package com.diezapp.diezapp.ui.calculations

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.diezapp.diezapp.ui.kit.ArtLine
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.art
import com.diezapp.diezapp.ui.kit.bump
import com.diezapp.diezapp.ui.kit.eased
import com.diezapp.diezapp.ui.kit.progress
import com.diezapp.diezapp.ui.kit.spark

/** Las teclas que se pulsan, en orden; la última de las doce es «=». */
private val TAPS = intArrayOf(0, 5, 2, 9, 6)
private const val KEYS = 12

/** Hasta aquí se va el recibo anterior; desde aquí se hace el nuevo. */
private const val GONE = 0.16f

private fun tapAt(index: Int) = 0.18f + index * 0.06f

/** El papel sale a tirones, como de una impresora. */
private fun printed(now: Float): Float {
    val steps = progress(now, 0.56f, 0.78f) * 4f
    val whole = steps.toInt()
    return (whole + eased(steps - whole, 0f, 1f)) / 4f
}

/** Una calculadora que teclea una cuenta y la guarda en un recibo con su reparto. */
@Composable
internal fun HistoryArt(time: () -> Float, modifier: Modifier) {
    val colors = Diez.colors
    val paper = remember {
        Path().apply {
            moveTo(72f, 100f)
            lineTo(72f, 24f)
            repeat(7) { tooth ->
                lineTo(76f + tooth * 8f, 18f)
                lineTo(80f + tooth * 8f, 24f)
            }
            lineTo(128f, 100f)
            close()
        }
    }
    val check = remember {
        PathMeasure().apply {
            setPath(
                Path().apply {
                    moveTo(-6f, 0.5f)
                    lineTo(-1.5f, 5f)
                    lineTo(6.5f, -4.5f)
                },
                false,
            )
        }
    }
    val segment = remember { Path() }

    Canvas(modifier) {
        val now = time()
        val leaving = now < GONE
        val away = if (leaving) eased(now, 0.03f, GONE) else 0f
        val out = if (leaving) 1f else printed(now)
        art(200f) {
            spark(now, 0.8f, Offset(44f, 48f), 0.85f, colors.chartFondo)
            spark(now, 0.84f, Offset(168f, 66f), 0.7f, colors.chartEnvio)
            spark(now, 0.76f, Offset(34f, 116f), 0.6f, colors.primary)

            // El recibo va debajo: lo que aún no ha salido lo tapa la calculadora.
            translate(0f, 70f * (1f - out) - 24f * away) {
                rotate(10f * away, Offset(100f, 60f)) {
                    val alpha = 1f - away * away
                    drawPath(paper, colors.background, alpha)
                    drawPath(paper, colors.secondary, alpha, ArtLine)
                    listOf(colors.chartEnvio to 22f, colors.chartFondo to 14f, colors.primary to 26f)
                        .forEachIndexed { row, (color, length) ->
                            val y = 40f + row * 14f
                            drawCircle(color, 3.8f, Offset(84f, y), alpha)
                            drawLine(
                                colors.onSurfaceVariant, Offset(93f, y), Offset(93f + length, y),
                                3.6f, StrokeCap.Round, alpha = alpha,
                            )
                        }
                }
            }

            val body = Offset(58f, 84f)
            drawRoundRect(colors.background, body, Size(84f, 102f), CornerRadius(15f))
            drawRoundRect(colors.primary, body, Size(84f, 102f), CornerRadius(15f), ArtLine)
            drawRoundRect(colors.heroBg, Offset(69f, 95f), Size(62f, 23f), CornerRadius(6f))

            // Las cifras entran por la derecha y empujan a las demás.
            val typed = FloatArray(TAPS.size) { if (leaving) 1f else progress(now, tapAt(it) + 0.02f, tapAt(it) + 0.05f) }
            val count = typed.sum()
            typed.forEachIndexed { index, shown ->
                val alpha = if (leaving) 1f - progress(now, 0.05f, 0.13f) else shown
                val x = 122f - (count - 1f - index) * 9.5f
                drawLine(colors.heroFg, Offset(x, 102f), Offset(x, 111f), 4.5f, StrokeCap.Round, alpha = alpha)
            }

            repeat(KEYS) { key ->
                val center = Offset(76f + key % 4 * 16f, 133f + key / 4 * 17f)
                val equals = key == KEYS - 1
                val tap = TAPS.indexOf(key)
                val lit = when {
                    equals -> bump(now, 0.5f, 0.58f)
                    tap >= 0 -> bump(now, tapAt(tap), tapAt(tap) + 0.09f)
                    else -> 0f
                }
                drawCircle(if (equals) colors.primary else colors.outline, 5.2f + 1.8f * lit, center)
                if (equals) {
                    val wave = progress(now, 0.52f, 0.64f)
                    if (wave > 0f && wave < 1f) {
                        drawCircle(colors.primary, 6f + 14f * wave, center, 1f - wave, Stroke(2.5f))
                    }
                } else {
                    drawCircle(colors.primary, 5.2f + 1.8f * lit, center, alpha = lit)
                }
            }

            // El sello de guardado.
            val stamp = if (leaving) 1f - away else progress(now, 0.79f, 0.86f) + 0.35f * bump(now, 0.79f, 0.9f)
            if (stamp > 0f) {
                translate(136f, 28f - 24f * away) {
                    scale(stamp, Offset.Zero) {
                        drawCircle(colors.background, 17f, Offset.Zero)
                        drawCircle(colors.primary, 13.5f, Offset.Zero)
                        val drawn = if (leaving) 1f else progress(now, 0.84f, 0.92f)
                        if (drawn > 0f) {
                            segment.rewind()
                            check.getSegment(0f, check.length * drawn, segment, true)
                            drawPath(segment, colors.onPrimary, style = Stroke(3.6f, cap = StrokeCap.Round, join = ArtLine.join))
                        }
                    }
                }
            }
        }
    }
}
