package com.diezapp.diezapp.ui.drive

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.BackupProgress
import com.diezapp.diezapp.domain.formatBytes
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezDialog

private val Stroke = 10.dp

/** El avance de la copia manual. Ocultarlo no la detiene. */
@Composable
fun BackupProgressDialog(progress: BackupProgress, onHide: () -> Unit) {
    val colors = Diez.colors
    DiezDialog(
        "Copia de seguridad",
        onHide,
        modal = true,
        actions = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                DialogCancelButton("Ocultar", onHide)
            }
        },
    ) {
        // Ancho fijo: si no, el diálogo cambiaría de tamaño con cada cifra.
        Column(Modifier.width(264.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(vertical = 12.dp).size(148.dp), contentAlignment = Alignment.Center) {
                val fraction = progress.fraction
                if (fraction == null) {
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
                progress.message,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.W600,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (progress.total > 0) {
                    "${formatBytes(progress.sent.toString())} de ${formatBytes(progress.total.toString())}"
                } else {
                    "Puedes ocultar esto y seguir usando la app"
                },
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
