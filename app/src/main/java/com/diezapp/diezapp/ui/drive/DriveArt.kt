package com.diezapp.diezapp.ui.drive

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import com.diezapp.diezapp.ui.kit.ArtLine
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezColors
import com.diezapp.diezapp.ui.kit.art
import com.diezapp.diezapp.ui.kit.bump
import com.diezapp.diezapp.ui.kit.eased
import com.diezapp.diezapp.ui.kit.progress
import com.diezapp.diezapp.ui.kit.spark
import kotlin.math.PI
import kotlin.math.sin

/** El alto del lienzo; de ancho mide 220. */
private const val SIDE = 150f
private const val SHEETS = 3
private const val FLIGHT = 0.24f

/** Hasta aquí se apaga el logo de la vuelta anterior; desde aquí se pinta otra vez. */
private const val EMPTIED = 0.16f

/** El logo ya está entero. */
private const val FULL = 0.76f

private fun leaves(sheet: Int) = EMPTIED + sheet * 0.15f
private fun arrives(sheet: Int) = leaves(sheet) + FLIGHT

/** Una onda que en 0 y en 1 vale lo mismo, para que el ciclo no dé saltos. */
private fun swing(now: Float, turns: Int) = sin(2 * PI * turns * now).toFloat()

/** A la misma distancia de su borde que el logo del suyo, para que el conjunto quede centrado. */
private val PhoneCenter = Offset(43f, 75f)

/** El hueco del logo, por donde entran las hojas. */
private val Mouth = Offset(164f, 76f)

/** El logo de Google Drive en sus medidas de SVG: sus tres franjas, una por hoja, con sus colores de marca. */
private val Bands = listOf(
    listOf(
        "M43.65 25L29.9 1.2c-1.35.8-2.5 1.9-3.3 3.3L1.2 48.5A9.06 9.06 0 0 0 0 53h27.5z" to Color(0xFF00AC47),
        "M43.65 25L57.4 1.2C56.05.4 54.5 0 52.9 0H34.4c-1.6 0-3.15.45-4.5 1.2z" to Color(0xFF00832D),
    ),
    listOf(
        "M73.4 26.5l-12.7-22c-.8-1.4-1.95-2.5-3.3-3.3L43.65 25 59.8 53h27.45c0-1.55-.4-3.1-1.2-4.5z" to
            Color(0xFFFFBA00),
        "M73.55 76.8c1.35-.8 2.5-1.9 3.3-3.3l1.6-2.75 7.65-13.25c.8-1.4 1.2-2.95 1.2-4.5H59.8z" to
            Color(0xFFEA4335),
    ),
    listOf(
        "M59.8 53H27.5L13.75 76.8c1.35.8 2.9 1.2 4.5 1.2h50.8c1.6 0 3.15-.45 4.5-1.2z" to Color(0xFF2684FC),
        "M6.6 66.85l3.85 6.65c.8 1.4 1.95 2.5 3.3 3.3L27.5 53H0c0 1.55.4 3.1 1.2 4.5z" to Color(0xFF0066DA),
    ),
)
private val LogoMouth = Offset(43.65f, 43.7f)
private const val LOGO_SCALE = 0.92f

/** Lo que alcanza la pintura desde el hueco hasta la última esquina del logo. */
private const val LOGO_REACH = 50f

/** El teléfono le pasa sus hojas a Google Drive; cada una pinta una franja del logo. */
@Composable
internal fun DriveArt(time: () -> Float, modifier: Modifier) {
    val colors = Diez.colors
    val bands = remember {
        Bands.map { band -> band.map { (data, color) -> PathParser().parsePathString(data).toPath() to color } }
    }
    // Una por arriba, otra por abajo y la última casi recta.
    val flights = remember {
        listOf(-46f, 46f, -14f).map { bend ->
            val path = Path().apply {
                moveTo(PhoneCenter.x, PhoneCenter.y)
                cubicTo(84f, PhoneCenter.y + bend, 124f, Mouth.y + bend, Mouth.x, Mouth.y)
            }
            PathMeasure().apply { setPath(path, false) }
        }
    }
    val check = remember {
        val path = Path().apply {
            moveTo(-6f, 0.5f)
            lineTo(-1.5f, 5f)
            lineTo(6.5f, -4.5f)
        }
        PathMeasure().apply { setPath(path, false) }
    }
    val paint = remember { Path() }
    val drawn = remember { Path() }

    Canvas(modifier) {
        val now = time()
        val tints = listOf(colors.primary, colors.chartFondo, colors.chartEnvio)
        art(SIDE) {
            spark(now, FULL + 0.01f, Offset(104f, 14f), 0.9f, colors.chartFondo)
            spark(now, FULL + 0.04f, Offset(208f, 30f), 0.75f, colors.chartEnvio)
            spark(now, FULL + 0.07f, Offset(112f, 128f), 0.6f, colors.primary)

            val float = 2.5f * swing(now, 2)
            translate(0f, float) {
                // Al completarse, una onda sale del logo.
                val ripple = progress(now, FULL, FULL + 0.18f)
                if (ripple > 0f && ripple < 1f) {
                    drawCircle(colors.primary, 40f + 20f * ripple, Mouth, 0.6f * (1f - ripple), Stroke(3f))
                }
                var hit = 0f
                repeat(SHEETS) { hit += bump(now, arrives(it) - 0.04f, arrives(it) + 0.09f) }
                scale(1f + 0.07f * hit + 0.1f * bump(now, FULL, FULL + 0.12f), Mouth) {
                    translate(Mouth.x - LogoMouth.x * LOGO_SCALE, Mouth.y - LogoMouth.y * LOGO_SCALE) {
                        scale(LOGO_SCALE, Offset.Zero) {
                            bands.forEachIndexed { index, band -> band(now, index, band, paint, colors.outline) }
                        }
                    }
                }
            }

            repeat(SHEETS) { index ->
                val along = progress(now, leaves(index), arrives(index))
                if (along > 0f && along < 1f) {
                    val measure = flights[index]
                    fun at(part: Float) = measure.getPosition(measure.length * eased(part, 0f, 1f)) +
                        Offset(0f, float * part)
                    // La estela.
                    for (step in 1..3) {
                        val part = along - 0.07f * step
                        if (part > 0f) drawCircle(tints[index], 3.4f - 0.7f * step, at(part), 0.6f - 0.15f * step)
                    }
                    // Se encoge al entrar en el hueco.
                    val size = 1f - eased(along, 0.68f, 1f)
                    sheet(at(along), size, 12f * swing(along, 1), tints[index], colors.background)
                }
            }
            phone(now, tints, colors)

            // El sello de guardado.
            val leaving = now < EMPTIED
            val stamp = if (leaving) {
                1f - eased(now, 0.02f, 0.1f)
            } else {
                progress(now, FULL, FULL + 0.07f) + 0.35f * bump(now, FULL, FULL + 0.11f)
            }
            if (stamp > 0f) {
                translate(196f, 108f + float) {
                    scale(stamp, Offset.Zero) {
                        drawCircle(colors.background, 16.5f, Offset.Zero)
                        drawCircle(colors.primary, 13f, Offset.Zero)
                        val shown = if (leaving) 1f else progress(now, FULL + 0.05f, FULL + 0.13f)
                        if (shown > 0f) {
                            drawn.rewind()
                            check.getSegment(0f, check.length * shown, drawn, true)
                            val line = Stroke(3.6f, cap = StrokeCap.Round, join = ArtLine.join)
                            drawPath(drawn, colors.onPrimary, style = line)
                        }
                    }
                }
            }
        }
    }
}

/** Una franja del logo: apagada, y encima la pintura que se extiende desde el hueco. */
private fun DrawScope.band(now: Float, index: Int, band: List<Pair<Path, Color>>, paint: Path, off: Color) {
    val spread = if (now < EMPTIED) {
        1f - eased(now, 0.02f, EMPTIED)
    } else {
        eased(now, arrives(index) - 0.03f, arrives(index) + 0.1f)
    }
    if (spread < 1f) band.forEach { (path, _) -> drawPath(path, off, 0.6f) }
    if (spread == 0f) return
    paint.rewind()
    paint.addOval(Rect(LogoMouth, LOGO_REACH * spread))
    clipPath(paint) { band.forEach { (path, color) -> drawPath(path, color) } }
}

/** El teléfono: cada renglón late cuando sale su hoja, y el teléfono da un respingo hacia atrás. */
private fun DrawScope.phone(now: Float, tints: List<Color>, colors: DiezColors) {
    var kick = 0f
    repeat(SHEETS) { kick += bump(now, leaves(it) - 0.01f, leaves(it) + 0.11f) }
    translate(-3.5f * kick, 0f) {
        rotate(-4f * kick, PhoneCenter) {
            val size = Size(50f, 86f)
            val corner = PhoneCenter - Offset(size.width / 2, size.height / 2)
            drawRoundRect(colors.background, corner, size, CornerRadius(12f))
            drawRoundRect(colors.secondary, corner, size, CornerRadius(12f), ArtLine)
            val x = PhoneCenter.x
            drawLine(colors.secondary, Offset(x - 5f, 43f), Offset(x + 5f, 43f), 3.5f, StrokeCap.Round)
            tints.forEachIndexed { row, tint ->
                val y = 61f + row * 17f
                val beat = bump(now, leaves(row) - 0.05f, leaves(row) + 0.08f)
                drawCircle(tint, 4.2f + 2.4f * beat, Offset(x - 12f, y))
                drawLine(colors.outline, Offset(x - 2f, y), Offset(x + 12f, y), 4f, StrokeCap.Round)
            }
        }
    }
}

/** Una hoja con dos renglones. */
private fun DrawScope.sheet(center: Offset, size: Float, tilt: Float, tint: Color, paper: Color) {
    translate(center.x, center.y) {
        rotate(tilt, Offset.Zero) {
            scale(size, Offset.Zero) {
                drawRoundRect(paper, Offset(-11f, -14f), Size(22f, 28f), CornerRadius(5f))
                drawRoundRect(tint, Offset(-11f, -14f), Size(22f, 28f), CornerRadius(5f), Stroke(3.8f))
                drawLine(tint, Offset(-4.5f, -4f), Offset(4.5f, -4f), 3f, StrokeCap.Round)
                drawLine(tint, Offset(-4.5f, 4f), Offset(1.5f, 4f), 3f, StrokeCap.Round)
            }
        }
    }
}
