package com.neartok.app.presentation.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neartok.app.core.model.PluginPaletteSpec
import com.neartok.app.presentation.customization.CustomizationConfig
import com.neartok.app.presentation.customization.ThemeMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

val LocalCustomization = staticCompositionLocalOf { CustomizationConfig() }
val LocalPluginPalette = staticCompositionLocalOf<PluginPaletteSpec?> { null }

/**
 * Material You 3 тема NearTok.
 *
 * Приоритет источников цвета:
 * 1. палитра .bip-плагина;
 * 2. системный dynamic color (Android 12+);
 * 3. ручной акцент;
 * 4. фирменная палитра NearTok.
 */
@Composable
fun NearTokTheme(
    config: CustomizationConfig,
    pluginPalette: PluginPaletteSpec? = null,
    content: @Composable () -> Unit,
) {
    val dark = when (config.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    var scheme: ColorScheme = when {
        pluginPalette != null -> pluginPalette.toColorScheme(dark)
        config.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        config.accent != null -> buildAccentScheme(config.accent!!, dark)
        dark -> FallbackDarkScheme
        else -> FallbackLightScheme
    }
    if (config.amoledBlack && dark) scheme = scheme.amoled()

    val shapes = Shapes(
        extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
        small = androidx.compose.foundation.shape.RoundedCornerShape((config.cornerRadiusDp * 0.45f).dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(config.cornerRadiusDp.dp),
        large = androidx.compose.foundation.shape.RoundedCornerShape((config.cornerRadiusDp * 1.4f).dp),
        extraLarge = androidx.compose.foundation.shape.RoundedCornerShape((config.cornerRadiusDp * 1.9f).dp),
    )

    CompositionLocalProvider(
        LocalCustomization provides config,
        LocalPluginPalette provides pluginPalette,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = nearTokTypography(config.descriptionFontScale),
            shapes = shapes,
            content = content,
        )
    }
}

// ---------------------------------------------------------------------------
// Фирменная палитра
// ---------------------------------------------------------------------------

private val FallbackLightScheme = lightColorScheme(
    primary = Color(0xFF6C00C8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEDBFF),
    onPrimaryContainer = Color(0xFF260048),
    secondary = Color(0xFF4C6A00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7F59B),
    onSecondaryContainer = Color(0xFF121F00),
    tertiary = Color(0xFF00696A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF9CF1F1),
    onTertiaryContainer = Color(0xFF002020),
    background = Color(0xFFFBF8FF),
    onBackground = Color(0xFF1C1B20),
    surface = Color(0xFFFBF8FF),
    onSurface = Color(0xFF1C1B20),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454E),
    surfaceTint = Color(0xFF6C00C8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F1FA),
    surfaceContainer = Color(0xFFEFEBF5),
    surfaceContainerHigh = Color(0xFFE9E4F0),
    surfaceContainerHighest = Color(0xFFE3DEEA),
    outline = Color(0xFF7A757F),
    outlineVariant = Color(0xFFCBC4CF),
)

private val FallbackDarkScheme = darkColorScheme(
    primary = Color(0xFFD8A8FF),
    onPrimary = Color(0xFF3D006F),
    primaryContainer = Color(0xFF58009F),
    onPrimaryContainer = Color(0xFFEEDBFF),
    secondary = Color(0xFFB9E86B),
    onSecondary = Color(0xFF233600),
    secondaryContainer = Color(0xFF354F00),
    onSecondaryContainer = Color(0xFFD7F59B),
    tertiary = Color(0xFF80D4D4),
    onTertiary = Color(0xFF003737),
    tertiaryContainer = Color(0xFF004F50),
    onTertiaryContainer = Color(0xFF9CF1F1),
    background = Color(0xFF0E0B14),
    onBackground = Color(0xFFE8E1EC),
    surface = Color(0xFF0E0B14),
    onSurface = Color(0xFFE8E1EC),
    surfaceVariant = Color(0xFF2B2831),
    onSurfaceVariant = Color(0xFFCBC4CF),
    surfaceTint = Color(0xFFD8A8FF),
    surfaceContainerLowest = Color(0xFF09060E),
    surfaceContainerLow = Color(0xFF16121C),
    surfaceContainer = Color(0xFF1A1620),
    surfaceContainerHigh = Color(0xFF241F2A),
    surfaceContainerHighest = Color(0xFF2F2935),
    outline = Color(0xFF958E9A),
    outlineVariant = Color(0xFF49454E),
)

// ---------------------------------------------------------------------------
// Ручной акцент
// ---------------------------------------------------------------------------

fun buildAccentScheme(accent: Color, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val hsl = accent.toHsl()
    val h = hsl[0]
    val s = max(0.28f, hsl[1])

    val primary = if (dark) hslColor(h, s * 0.82f, 0.80f) else hslColor(h, s, 0.42f)
    val onPrimary = if (primary.luminance() > 0.55f) Color(0xFF1A0026) else Color.White
    val primaryContainer = if (dark) hslColor(h, s * 0.9f, 0.30f) else hslColor(h, s * 0.85f, 0.91f)
    val onPrimaryContainer = if (dark) hslColor(h, s * 0.6f, 0.92f) else hslColor(h, s, 0.16f)

    val secondary = hslColor(h + 42f, s * 0.55f, if (dark) 0.78f else 0.38f)
    val onSecondary = if (secondary.luminance() > 0.55f) Color(0xFF1A1A00) else Color.White
    val secondaryContainer = if (dark) hslColor(h + 42f, s * 0.5f, 0.26f) else hslColor(h + 42f, s * 0.5f, 0.90f)
    val onSecondaryContainer = if (dark) hslColor(h + 42f, s * 0.4f, 0.92f) else hslColor(h + 42f, s * 0.6f, 0.15f)

    val tertiary = hslColor(h - 70f, s * 0.7f, if (dark) 0.78f else 0.36f)

    val surface = if (dark) hslColor(h, 0.18f, 0.07f) else hslColor(h, 0.30f, 0.985f)
    val surfaceLow = if (dark) hslColor(h, 0.17f, 0.10f) else hslColor(h, 0.30f, 0.965f)
    val surfaceHigh = if (dark) hslColor(h, 0.16f, 0.15f) else hslColor(h, 0.26f, 0.935f)
    val surfaceHighest = if (dark) hslColor(h, 0.15f, 0.20f) else hslColor(h, 0.24f, 0.905f)
    val onSurface = if (dark) hslColor(h, 0.12f, 0.92f) else hslColor(h, 0.20f, 0.11f)
    val variant = if (dark) hslColor(h, 0.14f, 0.24f) else hslColor(h, 0.22f, 0.91f)

    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = hslColor(h, s * 0.7f, if (dark) 0.42f else 0.72f),
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = if (tertiary.luminance() > 0.55f) Color(0xFF001A1A) else Color.White,
        tertiaryContainer = if (dark) hslColor(h - 70f, s * 0.6f, 0.28f) else hslColor(h - 70f, s * 0.6f, 0.90f),
        onTertiaryContainer = if (dark) hslColor(h - 70f, s * 0.4f, 0.92f) else hslColor(h - 70f, s * 0.6f, 0.12f),
        background = surface,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = variant,
        onSurfaceVariant = if (dark) hslColor(h, 0.10f, 0.78f) else hslColor(h, 0.12f, 0.32f),
        surfaceTint = primary,
        surfaceContainerLowest = if (dark) hslColor(h, 0.20f, 0.04f) else Color.White,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = if (dark) hslColor(h, 0.16f, 0.125f) else hslColor(h, 0.28f, 0.95f),
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHighest,
        outline = if (dark) hslColor(h, 0.10f, 0.60f) else hslColor(h, 0.12f, 0.47f),
        outlineVariant = if (dark) hslColor(h, 0.12f, 0.30f) else hslColor(h, 0.16f, 0.80f),
    )
}

fun ColorScheme.amoled(): ColorScheme = copy(
    background = Color.Black,
    onBackground = Color(0xFFE8E1EC),
    surface = Color.Black,
    onSurface = Color(0xFFE8E1EC),
    surfaceVariant = Color(0xFF141018),
    onSurfaceVariant = Color(0xFFC9C2CE),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF070509),
    surfaceContainer = Color(0xFF0C090F),
    surfaceContainerHigh = Color(0xFF141018),
    surfaceContainerHighest = Color(0xFF1D1821),
    outline = Color(0xFF6E6772),
    outlineVariant = Color(0xFF353039),
)

fun PluginPaletteSpec.toColorScheme(dark: Boolean): ColorScheme {
    val accent = primary?.let { Color(it.toInt()) }
    var scheme = if (accent != null) buildAccentScheme(accent, dark)
    else if (dark) darkColorScheme() else lightColorScheme()

    fun pick(value: Long?): Color? = value?.let { Color(it.toInt()) }

    pick(secondary)?.let { scheme = scheme.copy(secondary = it) }
    pick(tertiary)?.let { scheme = scheme.copy(tertiary = it) }
    pick(background)?.let { scheme = scheme.copy(background = it, surface = it) }
    pick(surface)?.let { scheme = scheme.copy(surface = it) }
    pick(surfaceVariant)?.let { scheme = scheme.copy(surfaceVariant = it) }
    pick(error)?.let { scheme = scheme.copy(error = it) }
    pick(onPrimary)?.let { scheme = scheme.copy(onPrimary = it) }
    return scheme
}

// ---------------------------------------------------------------------------
// Типографика и формы
// ---------------------------------------------------------------------------

fun nearTokTypography(descriptionScale: Float): Typography {
    val base = Typography()
    val scale = descriptionScale.coerceIn(0.8f, 1.6f)
    return base.copy(
        displayLarge = base.displayLarge.copy(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Black,
            fontSize = 54.sp,
            lineHeight = 60.sp,
            letterSpacing = (-1.4).sp,
        ),
        displayMedium = base.displayMedium.copy(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 44.sp,
            lineHeight = 50.sp,
            letterSpacing = (-1).sp,
        ),
        headlineLarge = base.headlineLarge.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.6).sp,
        ),
        headlineMedium = base.headlineMedium.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
        ),
        titleLarge = base.titleLarge.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
        ),
        titleMedium = base.titleMedium.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            lineHeight = 23.sp,
        ),
        bodyLarge = base.bodyLarge.copy(
            fontSize = 16.sp,
            lineHeight = 23.sp,
        ),
        bodyMedium = base.bodyMedium.copy(
            fontSize = (14f * scale).sp,
            lineHeight = (20f * scale).sp,
        ),
        bodySmall = base.bodySmall.copy(
            fontSize = (12f * scale).sp,
            lineHeight = (16f * scale).sp,
        ),
        labelLarge = base.labelLarge.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
        ),
        labelMedium = base.labelMedium.copy(
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            letterSpacing = 0.2.sp,
        ),
    )
}

// ---------------------------------------------------------------------------
// HSL-математика
// ---------------------------------------------------------------------------

private fun Color.toHsl(): FloatArray {
    val r = red
    val g = green
    val b = blue
    val maxV = max(r, max(g, b))
    val minV = min(r, min(g, b))
    val l = (maxV + minV) / 2f
    val d = maxV - minV
    if (d == 0f) return floatArrayOf(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f)).coerceAtLeast(0.0001f)
    val h = when (maxV) {
        r -> ((g - b) / d) % 6f
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l)
}

private fun hslColor(hue: Float, saturation: Float, lightness: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val c = (1f - abs(2f * l - 1f)) * s
    val hp = h / 60f
    val x = c * (1f - abs(hp % 2f - 1f))
    val (r1, g1, b1) = when (hp.toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = l - c / 2f
    return Color(r1 + m, g1 + m, b1 + m, 1f)
}

/** Утилита для UI: показать цвет в hex. */
fun Color.toHexString(): String = String.format("#%08X", toArgb())
