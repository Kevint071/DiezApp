package com.diezapp.diezapp.ui.kit

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** `get_colors` de `shared/presentation/theme.py`, más lo que Flet saca de su tema (medido en las capturas). */
@Immutable
data class DiezColors(
    val isDark: Boolean,
    /** Fondo de página: lo pone el tema de Flet, no `surface`. */
    val background: Color,
    val surface: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val divider: Color,
    val headerDivider: Color,
    val cardBg: Color,
    val heroBg: Color,
    val heroFg: Color,
    val navigationIndicator: Color,
    val navigationSelectedIcon: Color,
    val inputBorder: Color,
    val inputFocused: Color,
    val primary: Color,
    val primaryLight: Color,
    val summaryTotalBg: Color,
    val summaryTotalFg: Color,
    val summaryTotalBorder: Color?,
    val secondary: Color,
    val onPrimary: Color,
    val error: Color,
    val errorBg: Color,
    val warning: Color,
    val warningBg: Color,
    val edit: Color,
    val button: Color,
    val onButton: Color,
    val chartEnvio: Color,
    val chartFondo: Color,
)

val LightColors = DiezColors(
    isDark = false,
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFF8FAFC),
    onSurface = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF64748B),
    outline = Color(0xFFE2E8F0),
    divider = Color(0xFFF1F5F9),
    headerDivider = Color(0xFFE1E2E4),
    cardBg = Color(0xFFFFFFFF),
    heroBg = Color(0xFFD1FAE5),
    heroFg = Color(0xFF064E3B),
    navigationIndicator = Color(0xFFDCFCE7),
    navigationSelectedIcon = Color(0xFF3B4858),
    inputBorder = Color(0xFF94A3B8),
    inputFocused = Color(0xFF64748B),
    primary = Color(0xFF059669),
    primaryLight = Color(0xFF10B981),
    summaryTotalBg = Color(0xFF059669),
    summaryTotalFg = Color(0xFFFFFFFF),
    summaryTotalBorder = null,
    secondary = Color(0xFF0D9488),
    onPrimary = Color(0xFFFFFFFF),
    error = Color(0xFFDC2626),
    errorBg = Color(0xFFFEE2E2),
    warning = Color(0xFFB45309),
    warningBg = Color(0xFFFEF3C7),
    edit = Color(0xFFCA8A04),
    button = Color(0xFF047857),
    onButton = Color(0xFFFFFFFF),
    chartEnvio = Color(0xFF2563EB),
    chartFondo = Color(0xFFD97706),
)

val DarkColors = DiezColors(
    isDark = true,
    background = Color(0xFF121212),
    surface = Color(0xFF0F172A),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    divider = Color(0xFF1E293B),
    headerDivider = Color(0xFF2D323A),
    cardBg = Color(0xFF1E293B),
    heroBg = Color(0xFF064E3B),
    heroFg = Color(0xFFA7F3D0),
    navigationIndicator = Color(0xFF064E3B),
    navigationSelectedIcon = Color(0xFFD7E3F7),
    inputBorder = Color(0xFF475569),
    inputFocused = Color(0xFF94A3B8),
    primary = Color(0xFF34D399),
    primaryLight = Color(0xFF34D399),
    summaryTotalBg = Color(0xFF1E293B),
    summaryTotalFg = Color(0xFFF1F5F9),
    summaryTotalBorder = Color(0xFF34D399),
    secondary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFFF1F5F9),
    error = Color(0xFFFCA5A5),
    errorBg = Color(0xFF371520),
    warning = Color(0xFFFCD34D),
    warningBg = Color(0xFF3A2A08),
    edit = Color(0xFFFACC15),
    button = Color(0xFF34D399),
    onButton = Color(0xFF022C22),
    chartEnvio = Color(0xFF60A5FA),
    chartFondo = Color(0xFFFBBF24),
)

private val LocalDiezColors = staticCompositionLocalOf { LightColors }

object Diez {
    val colors: DiezColors
        @Composable @ReadOnlyComposable get() = LocalDiezColors.current
}

/** Lo que hereda todo `ft.Text`: 14, interlineado 1,43 proporcional y espaciado 0,25. */
val BaseTextStyle = TextStyle(
    fontSize = 14.sp,
    lineHeight = 1.43.em,
    letterSpacing = 0.25.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    // Sin redondear cada letra a píxeles enteros, como mide Flutter: si no, salen un 2 % más estrechas.
    textMotion = TextMotion.Animated,
)

/** `LIGHT_THEME` y `DARK_THEME`: es lo que usan los componentes de Material que queden (radios, campos). */
private val LightScheme = lightColorScheme(
    primary = LightColors.primary,
    onPrimary = Color.White,
    primaryContainer = LightColors.heroBg,
    onPrimaryContainer = LightColors.heroFg,
    secondary = LightColors.secondary,
    secondaryContainer = Color(0xFFD7E3F7),
    onSecondaryContainer = LightColors.navigationSelectedIcon,
    background = LightColors.background,
    surface = LightColors.surface,
    onSurface = LightColors.onSurface,
    onSurfaceVariant = LightColors.onSurfaceVariant,
    outline = LightColors.outline,
    surfaceContainerHighest = LightColors.cardBg,
    error = LightColors.error,
)

private val DarkScheme = darkColorScheme(
    primary = DarkColors.primary,
    onPrimary = Color(0xFF064E3B),
    primaryContainer = DarkColors.heroBg,
    onPrimaryContainer = DarkColors.heroFg,
    secondary = DarkColors.secondary,
    secondaryContainer = Color(0xFF3B4858),
    onSecondaryContainer = DarkColors.navigationSelectedIcon,
    background = DarkColors.background,
    surface = DarkColors.surface,
    onSurface = DarkColors.onSurface,
    onSurfaceVariant = DarkColors.onSurfaceVariant,
    outline = DarkColors.outline,
    surfaceContainerHighest = DarkColors.cardBg,
    error = DarkColors.error,
)

@Composable
fun DiezTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme) {
        CompositionLocalProvider(
            LocalDiezColors provides colors,
            LocalTextStyle provides BaseTextStyle,
            LocalContentColor provides colors.onSurface,
            content = content,
        )
    }
}
