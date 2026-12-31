package com.diezapp.diezapp.ui.drive

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.BackupProgress
import com.diezapp.diezapp.data.BackupStatus
import com.diezapp.diezapp.data.BackupSummary
import com.diezapp.diezapp.domain.formatBytes
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogContentPadding
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezDialog
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private val Stroke = 10.dp
private val NoSpacePadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 8.dp)

/** El avance de la copia manual. Ocultarlo no la detiene. Con [noSpace], acabó porque no cabía. */
@Composable
fun BackupProgressDialog(progress: BackupProgress, noSpace: BackupSummary?, onHide: () -> Unit) {
    val colors = Diez.colors
    DiezDialog(
        "Copia de seguridad",
        onHide,
        modal = true,
        // Sin espacio no lleva título: el aro y la frase ya lo dicen.
        header = if (noSpace != null) ({}) else null,
        // Sin cabecera sobra el margen de arriba del cuerpo.
        contentPadding = if (noSpace == null) DialogContentPadding else NoSpacePadding,
        actions = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (noSpace == null) DialogCancelButton("Ocultar", onHide) else DialogPrimaryButton("Cerrar", onHide)
            }
        },
    ) {
        // Ancho fijo: si no, el diálogo cambiaría de tamaño con cada cifra.
        Column(Modifier.width(264.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Sin espacio el aro encoge: manda lo que hay que leer.
            val ring = if (noSpace == null) 148.dp else 80.dp
            Box(Modifier.padding(vertical = 12.dp).size(ring), contentAlignment = Alignment.Center) {
                val fraction = progress.fraction
                if (noSpace != null) {
                    FullRing(fraction ?: 0f)
                } else if (fraction == null) {
                    CircularProgressIndicator(
                        Modifier.fillMaxSize(),
                        color = colors.primary,
                        strokeWidth = Stroke,
                        trackColor = colors.outline,
                        strokeCap = StrokeCap.Round,
                    )
                    Icon(Icons.Outlined.CloudUpload, null, Modifier.size(44.dp), tint = colors.primary)
                } else {
                    val shown by animateFloatAsState(fraction, label = "backup")
                    CircularProgressIndicator(
                        { shown },
                        Modifier.fillMaxSize(),
                        color = colors.primary,
                        strokeWidth = Stroke,
                        trackColor = colors.outline,
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        "${(fraction * 100).toInt()} %",
                        color = colors.onSurface,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (noSpace == null) progress.message else "Drive está lleno",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.onSurface,
                fontSize = if (noSpace == null) 15.sp else 19.sp,
                fontWeight = if (noSpace == null) FontWeight.W600 else FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            if (noSpace != null) {
                NoSpaceHelp(noSpace)
            } else {
                Spacer(Modifier.height(4.dp))
                Text(
                    if (progress.total > 0) {
                        "${formatBytes(progress.sent.toString())} de ${formatBytes(progress.total.toString())}"
                    } else {
                        "Puedes ocultar esto y seguir usando la app"
                    },
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Qué cuenta está llena y qué hacer o, si la copia fue parcial, que no se perdió del todo. */
@Composable
private fun NoSpaceHelp(summary: BackupSummary) {
    val colors = Diez.colors
    Spacer(Modifier.height(10.dp))
    summary.full.forEach {
        Text(it, color = colors.onSurface, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
    Spacer(Modifier.height(4.dp))
    Text(
        if (summary.status == BackupStatus.PARTIAL) {
            "La copia sí se guardó en la otra cuenta."
        } else {
            "Libera espacio y vuelve a intentarlo."
        },
        color = colors.onSurfaceVariant,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
    )
}

/** El aro se llena desde [start] y se pone rojo; al no caber más, se sacude y aparece la nube tachada. */
@Composable
private fun FullRing(start: Float) {
    val colors = Diez.colors
    // Más fino que el de la subida: aquí el aro acompaña, no protagoniza.
    val stroke = 6.dp
    val fill = remember { Animatable(start) }
    val shake = remember { Animatable(0f) }
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        fill.animateTo(1f, tween(900))
        launch { shake.animateTo(1f, tween(500)) }
        pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            // Tres vaivenes que se van apagando.
            translationX = 9.dp.toPx() * (1f - shake.value) * sin(6 * PI * shake.value).toFloat()
        },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            { fill.value },
            Modifier.fillMaxSize(),
            color = lerp(colors.primary, colors.error, fill.value),
            strokeWidth = stroke,
            trackColor = colors.outline,
            strokeCap = StrokeCap.Round,
        )
        Icon(
            Icons.Outlined.CloudOff,
            null,
            Modifier.size(32.dp).graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
            tint = colors.error,
        )
    }
}
