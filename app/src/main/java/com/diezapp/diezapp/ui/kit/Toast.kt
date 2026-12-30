package com.diezapp.diezapp.ui.kit

import android.view.animation.PathInterpolator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class ToastKind(val durationMs: Int) {
    Success(3500),
    Info(3500),

    // Las malas noticias duran más: suelen pedir que se haga algo.
    Warning(5000),
    Error(6000),
}

/** Una instancia cada vez: comparar por identidad hace que repetir el mismo texto vuelva a animar. */
class Toast(val message: String, val kind: ToastKind, val detail: String?) {
    val durationMs = kind.durationMs + if (detail != null) 1500 else 0
}

/** El aviso en pantalla. Vive en la app, no en una pantalla: sobrevive a la navegación. */
class ToastState {
    var current by mutableStateOf<Toast?>(null)
        private set

    fun show(message: String, kind: ToastKind = ToastKind.Info, detail: String? = null) {
        current = Toast(message, kind, detail)
    }

    fun dismiss(toast: Toast) {
        if (current === toast) current = null
    }
}

private const val ENTER_MS = 250
private val ToastShape = RoundedCornerShape(16.dp)

// Las curvas de Flutter.
private val ElasticOut = Easing { t ->
    if (t == 0f || t == 1f) t
    else (2f.pow(-10f * t) * sin((t - 0.1f) * (2 * PI.toFloat()) / 0.4f)) + 1f
}
private val EaseOutBack = PathInterpolator(0.175f, 0.885f, 0.32f, 1.275f).let { path ->
    Easing(path::getInterpolation)
}
private val EaseOutCubic = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

@Composable
fun ToastHost(state: ToastState, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = state.current,
        modifier = modifier,
        contentAlignment = Alignment.BottomCenter,
        transitionSpec = { fadeIn(tween(ENTER_MS)) togetherWith fadeOut(tween(ENTER_MS)) },
        label = "toast",
    ) { toast ->
        if (toast == null) {
            Box(Modifier.fillMaxWidth())
        } else {
            LaunchedEffect(toast) {
                delay(ENTER_MS + toast.durationMs.toLong())
                state.dismiss(toast)
            }
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Alignment.Center) {
                ToastCard(toast) { state.dismiss(toast) }
            }
        }
    }
}

@Composable
private fun ToastCard(toast: Toast, onDismiss: () -> Unit) {
    val colors = Diez.colors
    val (icon, accent, tint) = when (toast.kind) {
        ToastKind.Success -> Triple(Icons.Rounded.Check, colors.primary, colors.heroBg)
        ToastKind.Warning -> Triple(Icons.Rounded.PriorityHigh, colors.warning, colors.warningBg)
        ToastKind.Error -> Triple(Icons.Rounded.Close, colors.error, colors.errorBg)
        ToastKind.Info ->
            Triple(Icons.Outlined.Info, colors.secondary, colors.secondary.copy(alpha = 0.14f))
    }
    val scale = remember { Animatable(0.5f) }
    val rotation = remember { Animatable(-0.35f) }
    val slide = remember { Animatable(0.04f) }
    val countdown = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        // Flet anima al terminar la entrada del aviso.
        delay(ENTER_MS.toLong())
        coroutineScope {
            launch { scale.animateTo(1f, tween(480, easing = ElasticOut)) }
            launch { rotation.animateTo(0f, tween(420, easing = EaseOutBack)) }
            launch { slide.animateTo(0f, tween(360, easing = EaseOutCubic)) }
            launch { countdown.animateTo(0f, tween(toast.durationMs, easing = LinearEasing)) }
        }
    }
    Column(
        Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .shadow(6.dp, ToastShape)
            .clip(ToastShape)
            .background(colors.cardBg)
            .border(1.dp, colors.outline, ToastShape)
            .pointerInput(toast) {
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged > 24.dp.toPx()) onDismiss() },
                ) { _, amount -> dragged += amount }
            }
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.padding(start = 12.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        rotationZ = rotation.value * (180f / PI.toFloat())
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = accent)
            }
            Column(
                Modifier.weight(1f).graphicsLayer { translationX = slide.value * size.width },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(toast.message, color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                if (toast.detail != null) {
                    Text(
                        toast.detail,
                        color = colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .graphicsLayer {
                    scaleX = countdown.value
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(accent),
        )
    }
}
