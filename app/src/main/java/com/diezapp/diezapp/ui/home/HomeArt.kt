package com.diezapp.diezapp.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.graphics.drawscope.scale
import com.diezapp.diezapp.ui.kit.ArtLine
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.art
import com.diezapp.diezapp.ui.kit.bump
import com.diezapp.diezapp.ui.kit.progress

/** El lado del lienzo de los dibujos de Inicio. */
private const val SIDE = 120f

/** Una moneda que se reparte por tres caminos. */
@Composable
internal fun SplitArt(time: () -> Float, modifier: Modifier) {
    val colors = Diez.colors
    val coin = Offset(60f, 25f)
    val ends = listOf(20f to colors.chartEnvio, 60f to colors.chartFondo, 100f to colors.primary)
    val routes = remember {
        ends.map { (x, _) ->
            Path().apply {
                moveTo(60f, 46f)
                cubicTo(60f, 70f, x, 58f, x, 90f)
            }
        }
    }
    val measures = remember { routes.map { PathMeasure().apply { setPath(it, false) } } }
    val peso = remember {
        Path().apply {
            moveTo(66f, 20f)
            cubicTo(64f, 15f, 54f, 15f, 54f, 20.5f)
            cubicTo(54f, 26f, 66f, 24f, 66f, 29.5f)
            cubicTo(66f, 35f, 56f, 35f, 54f, 30f)
            moveTo(60f, 13f)
            lineTo(60f, 37f)
        }
    }
    Canvas(modifier) {
        val now = time()
        art(SIDE) {
            routes.forEach { drawPath(it, colors.outline, style = ArtLine) }
            ends.forEachIndexed { index, (x, color) ->
                val leaves = 0.06f + index * 0.05f
                val arrives = leaves + 0.24f
                val along = progress(now, leaves, arrives)
                if (along > 0f && along < 1f) {
                    val measure = measures[index]
                    drawCircle(color, 5f, measure.getPosition(measure.length * FastOutSlowInEasing.transform(along)))
                }
                drawCircle(color, 10f + 4f * bump(now, arrives - 0.03f, arrives + 0.13f), Offset(x, 100f))
            }
            scale(1f - 0.1f * bump(now, 0f, 0.16f), coin) {
                drawCircle(colors.primary, 21f, coin, style = ArtLine)
                drawPath(peso, colors.primary, style = Stroke(3.5f, cap = StrokeCap.Round))
            }
        }
    }
}

/** Un calendario que recorre sus días hasta el último. */
@Composable
internal fun CalendarArt(time: () -> Float, modifier: Modifier) {
    val colors = Diez.colors
    Canvas(modifier) {
        val now = time()
        art(SIDE) {
            val hop = 3f * bump(now, 0.46f, 0.6f)
            drawRoundRect(colors.secondary, Offset(14f, 20f), Size(92f, 88f), CornerRadius(16f), ArtLine)
            drawLine(colors.secondary, Offset(14f, 46f), Offset(106f, 46f), ArtLine.width)
            listOf(40f, 80f).forEach { x ->
                drawLine(colors.secondary, Offset(x, 12f - hop), Offset(x, 28f - hop), ArtLine.width, StrokeCap.Round)
            }
            repeat(DAYS) { day ->
                val center = Offset(36f + day % 3 * 24f, 66f + day / 3 * 22f)
                val starts = 0.5f + day * 0.055f
                val lit = bump(now, starts, starts + 0.17f)
                val last = day == DAYS - 1
                drawCircle(if (last) colors.secondary else colors.outline, 5.5f + 2.5f * lit, center)
                if (!last) drawCircle(colors.secondary, 5.5f + 2.5f * lit, center, alpha = lit)
            }
        }
    }
}

private const val DAYS = 6
