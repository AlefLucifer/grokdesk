package com.aras.client.ui.compose

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import com.aras.client.R
import androidx.compose.material3.Typography
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.aras.client.AppConfig
import com.aras.client.handler.MmkvManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

private val LightColor = lightColorScheme(
    primary = Color(0xFF4F46E5), // Darli indigo (darker sky)
    onPrimary = Color(0xFFFFFFFF), // White
    primaryContainer = Color(0xFFE0E7FF), // Pale indigo
    onPrimaryContainer = Color(0xFF1E1B4B), // Deep indigo
    secondary = Color(0xFF6366F1), // Indigo
    onSecondary = Color(0xFFFFFFFF), // White
    secondaryContainer = Color(0xFFE0E7FF), // Pale indigo
    onSecondaryContainer = Color(0xFF312E81), // Deep indigo
    tertiary = Color(0xFF7C3AED), // Indigo (protocol badges)
    onTertiary = Color(0xFFFFFFFF), // White
    tertiaryContainer = Color(0xFFEDE9FE), // Pale indigo
    onTertiaryContainer = Color(0xFF2E1065), // Deep indigo
    error = Color(0xFFBA1A1A), // Red
    errorContainer = Color(0xFFFFDAD6), // Light Red
    onError = Color(0xFFFFFFFF), // White
    onErrorContainer = Color(0xFF410002), // Dark Red
    background = Color(0xFFF8F7FF), // Soft indigo white
    onBackground = Color(0xFF17172A), // Dark neutral
    surface = Color(0xFFFFFFFF), // White
    onSurface = Color(0xFF17172A), // Dark neutral
    surfaceVariant = Color(0xFFECECF7), // Cool lavender
    onSurfaceVariant = Color(0xFF4B4B63), // Cool gray
    outline = Color(0xFF71718A), // Cool gray
    outlineVariant = Color(0xFFDDDDF0), // Pale lavender
    inverseSurface = Color(0xFF27273D), // Deep indigo
    inverseOnSurface = Color(0xFFF8F7FF), // Soft white
    inversePrimary = Color(0xFFA5B4FC), // Light Blue
    scrim = Color(0xFF000000), // Black
    surfaceTint = Color(0xFF4F46E5), // Darli indigo
    surfaceContainerLowest = Color(0xFFFFFFFF), // White
    surfaceContainerLow = Color(0xFFF7F7FC), // Light Soft white
    surfaceContainer = Color(0xFFF0F0F9), // Soft white Lavender
    surfaceContainerHigh = Color(0xFFE9E9F4), // Lavender
    surfaceContainerHighest = Color(0xFFE2E2EF), // Deep Lavender
)

private val DarkColor = darkColorScheme(
    primary = Color(0xFFA5B4FC), // Light Darli indigo
    onPrimary = Color(0xFF1E1B4B), // Deep indigo
    primaryContainer = Color(0xFF4338CA), // Deep indigo
    onPrimaryContainer = Color(0xFFE0E7FF), // Pale indigo
    secondary = Color(0xFF818CF8), // Light indigo
    onSecondary = Color(0xFF1E1B4B), // Deep indigo
    secondaryContainer = Color(0xFF3730A3), // Deep indigo
    onSecondaryContainer = Color(0xFFE0E7FF), // Pale indigo
    tertiary = Color(0xFFC4B5FD), // Light violet
    onTertiary = Color(0xFF2E1065), // Deep indigo
    tertiaryContainer = Color(0xFF5B21B6), // Navy
    onTertiaryContainer = Color(0xFFF3E8FF), // Pale indigo
    error = Color(0xFFFFB4AB), // Light Red
    errorContainer = Color(0xFF93000A), // Dark Red
    onError = Color(0xFF690005), // Deep Red
    onErrorContainer = Color(0xFFFFDAD6), // Light Red
    background = Color(0xFF12121F), // Dark neutral
    onBackground = Color(0xFFE8E8F5), // Cool light
    surface = Color(0xFF1B1B2C), // Dark neutral Surface
    onSurface = Color(0xFFE8E8F5), // Cool light
    surfaceVariant = Color(0xFF2A2A40), // Dark neutral
    onSurfaceVariant = Color(0xFFC7C7DA), // Cool light Gray
    outline = Color(0xFF9292AA), // Cool gray
    outlineVariant = Color(0xFF353550), // Dark neutral
    inverseSurface = Color(0xFFE8E8F5), // Cool light
    inverseOnSurface = Color(0xFF12121F), // Dark neutral
    inversePrimary = Color(0xFF4F46E5), // Darli indigo
    scrim = Color(0xFF000000), // Black
    surfaceTint = Color(0xFFA5B4FC), // Light Blue
    surfaceContainerLowest = Color(0xFF17172A), // Near Dark neutral
    surfaceContainerLow = Color(0xFF202034), // Dark neutral
    surfaceContainer = Color(0xFF28283E), // Dark neutral
    surfaceContainerHigh = Color(0xFF303049), // Gray Dark neutral
    surfaceContainerHighest = Color(0xFF3A3A55), // Gray
)

// Glass: the app's own Darli indigo palette over one solid canvas (#0B0C1A dark,
// #EEF2F8 light). Surfaces stay in the same family so anything not drawn as a
// glass pane still sits calmly on the canvas.
private val GlassDarkColor = darkColorScheme(
    primary = Color(0xFF818CF8), // Indigo
    onPrimary = Color(0xFF1E1B4B), // Deep indigo
    primaryContainer = Color(0xFF3730A3), // Deep indigo
    onPrimaryContainer = Color(0xFFE0E7FF), // Pale indigo
    secondary = Color(0xFFA5B4FC), // Light indigo
    onSecondary = Color(0xFF1E1B4B), // Deep indigo
    secondaryContainer = Color(0xFF312E81), // Deep indigo
    onSecondaryContainer = Color(0xFFE0E7FF), // Pale indigo
    tertiary = Color(0xFFC4B5FD), // Violet
    onTertiary = Color(0xFF2E1065), // Deep violet ink
    tertiaryContainer = Color(0xFF4C1D95), // Deep violet
    onTertiaryContainer = Color(0xFFF3E8FF), // Pale violet
    error = Color(0xFFFFB4AB), // Light Red
    errorContainer = Color(0xFF93000A), // Dark Red
    onError = Color(0xFF690005), // Deep Red
    onErrorContainer = Color(0xFFFFDAD6), // Light Red
    background = GlassCanvas,
    onBackground = Color(0xFFE8E8F5), // Cool White
    surface = Color(0xFF151526), // Ink Navy
    onSurface = Color(0xFFF3F3FA), // Cool White
    surfaceVariant = Color(0xFF22223A), // Raised Navy
    onSurfaceVariant = Color(0xFFC7C7DA), // Cool Light Gray
    outline = Color(0xFF9292AA), // Cool Gray
    outlineVariant = Color(0xFF303049), // Navy Hairline
    inverseSurface = Color(0xFFF3F3FA), // Cool White
    inverseOnSurface = Color(0xFF151526), // Ink Navy
    inversePrimary = Color(0xFF4F46E5), // Darli indigo
    scrim = Color(0xFF05060D), // Near Black
    surfaceTint = Color(0xFF818CF8), // Indigo
    surfaceContainerLowest = Color(0xFF0F0F20), // Canvas Ink
    surfaceContainerLow = Color(0xFF17172A), // Ink Navy
    surfaceContainer = Color(0xFF1D1D32), // Navy
    surfaceContainerHigh = Color(0xFF25253C), // Raised Navy
    surfaceContainerHighest = Color(0xFF303049), // High Navy
)

private val GlassLightColor = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF6366F1),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF312E81),
    tertiary = Color(0xFF7C3AED),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEDE9FE),
    onTertiaryContainer = Color(0xFF2E1065),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onError = Color(0xFFFFFFFF),
    onErrorContainer = Color(0xFF410002),
    background = LightLiquidGlassPalette.canvas,
    onBackground = Color(0xFF17172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17172A),
    surfaceVariant = Color(0xFFECECF7),
    onSurfaceVariant = Color(0xFF4B4B63),
    outline = Color(0xFF71718A),
    outlineVariant = Color(0xFFDDDDF0),
    inverseSurface = Color(0xFF27273D),
    inverseOnSurface = Color(0xFFF4F3FB),
    inversePrimary = Color(0xFFA5B4FC),
    scrim = Color(0xFF000000),
    surfaceTint = Color(0xFF4F46E5),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7FC),
    surfaceContainer = Color(0xFFF0F0F9),
    surfaceContainerHigh = Color(0xFFE9E9F4),
    surfaceContainerHighest = Color(0xFFE2E2EF),
)

// Semantic Colors
val colorPing = Color(0xFF34A853) // Green
val colorPingRed = Color(0xFFE1554F) // Soft Red
val colorConfigType = Color(0xFF6366F1) // Indigo (protocol badges)
val colorFabActive = Color(0xFF4F46E5) // Darli indigo
val colorFabInactiveLight = Color(0xFFB9B9CC) // Cool gray
val colorFabInactiveDark = Color(0xFF494960) // Dark neutral
val dividerColorLight = Color(0xFFDDDDF0) // Pale lavender
val dividerColorDark = Color(0xFF353550) // Dark neutral
val colorSelectedGlow = Color(0xFF818CF8) // Accent glow for selected card

// Toast Colors 70%
val toastNormalBgLight = Color(0xB3353A3E) // Dark neutral
val toastNormalBgDark = Color(0xB34A4F54) // Darker Gray
val toastSuccessBg = Color(0xB3388E3C) // Green
val toastErrorBg = Color(0xB3D50000) // Red
val toastInfoBg = Color(0xB33F51B5) // Indigo Blue
val toastIconCircleBg = Color(0x33FFFFFF) // Semi-transparent White
val toastTextColor = Color.White // White

// The app owns its theme outright, never deriving a mode from the device except
// when the user picks a dynamic appearance. Normal keeps the stock flat Material
// surfaces; Glass switches the whole app to NullUI's liquid-glass materials.
enum class AppThemeMode(val code: String) {
    NORMAL("normal"),
    GLASS("glass");

    companion object {
        fun fromCode(code: String?): AppThemeMode =
            entries.firstOrNull { it.code == code } ?: NORMAL
    }
}

enum class ThemeAppearance(val code: String, val isDark: Boolean) {
    DARK("dark", true),
    LIGHT("light", false),
    DARK_DYNAMIC("dark_dynamic", true),
    LIGHT_DYNAMIC("light_dynamic", false),
    CUSTOM("custom", true);

    val isDynamic: Boolean get() = this == DARK_DYNAMIC || this == LIGHT_DYNAMIC

    companion object {
        fun fromCode(code: String?): ThemeAppearance =
            entries.firstOrNull { it.code == code } ?: DARK_DYNAMIC
    }
}

val DefaultCustomPrimary = Color(0xFF6366F1)
val DefaultCustomBackground = Color(0xFF0B0A18)

data class ThemeState(
    val mode: AppThemeMode = AppThemeMode.NORMAL,
    val appearance: ThemeAppearance = ThemeAppearance.DARK_DYNAMIC,
    val customPrimary: Color = DefaultCustomPrimary,
    val customBackground: Color = DefaultCustomBackground,
)

private fun encodeThemeCode(state: ThemeState): String = "${state.mode.code}:${state.appearance.code}"

/** Reads both new ("glass:light") and legacy ("light_normal", "glass") keys. */
private fun parseThemeCode(stored: String?): Pair<AppThemeMode, ThemeAppearance>? {
    if (stored.isNullOrBlank()) return null
    val parts = stored.split(':')
    if (parts.size == 2) {
        val mode = AppThemeMode.entries.firstOrNull { it.code == parts[0] }
        val appearance = ThemeAppearance.entries.firstOrNull { it.code == parts[1] }
        if (mode != null && appearance != null) return mode to appearance
    }
    return when (stored) {
        "dark_dynamic" -> AppThemeMode.NORMAL to ThemeAppearance.DARK_DYNAMIC
        "dark_normal" -> AppThemeMode.NORMAL to ThemeAppearance.DARK
        "light_dynamic" -> AppThemeMode.NORMAL to ThemeAppearance.LIGHT_DYNAMIC
        "light_normal" -> AppThemeMode.NORMAL to ThemeAppearance.LIGHT
        "glass" -> AppThemeMode.GLASS to ThemeAppearance.DARK
        "glass_dark" -> AppThemeMode.GLASS to ThemeAppearance.DARK
        "glass_light" -> AppThemeMode.GLASS to ThemeAppearance.LIGHT
        "glass_dynamic_dark" -> AppThemeMode.GLASS to ThemeAppearance.DARK_DYNAMIC
        "glass_dynamic_light" -> AppThemeMode.GLASS to ThemeAppearance.LIGHT_DYNAMIC
        else -> null
    }
}

private fun encodeColor(color: Color): String = String.format(Locale.US, "#%08X", color.toArgb())

private fun decodeColor(stored: String?, fallback: Color): Color =
    if (stored.isNullOrBlank()) fallback
    else try {
        Color(AndroidColor.parseColor(stored))
    } catch (_: IllegalArgumentException) {
        fallback
    }

/** Readable ink (dark or light) for content drawn on top of [color]. */
internal fun readableInkOn(color: Color): Color = contrastInk(color)

object ThemeManager {
    private fun readState(): ThemeState {
        val stored = MmkvManager.decodeSettingsString(AppConfig.PREF_APP_THEME)
        val parsed = parseThemeCode(stored)
        return ThemeState(
            mode = parsed?.first ?: AppThemeMode.NORMAL,
            appearance = parsed?.second ?: ThemeAppearance.DARK_DYNAMIC,
            customPrimary = decodeColor(
                MmkvManager.decodeSettingsString(AppConfig.PREF_THEME_CUSTOM_PRIMARY),
                DefaultCustomPrimary
            ),
            customBackground = decodeColor(
                MmkvManager.decodeSettingsString(AppConfig.PREF_THEME_CUSTOM_BACKGROUND),
                DefaultCustomBackground
            ),
        )
    }

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<ThemeState> = _state.asStateFlow()

    private fun update(newState: ThemeState) {
        ThemePersistence.persist(newState)
        _state.value = newState
    }

    fun setMode(mode: AppThemeMode) = update(_state.value.copy(mode = mode))

    fun setAppearance(appearance: ThemeAppearance) = update(_state.value.copy(appearance = appearance))

    fun setCustomPrimary(color: Color) = update(_state.value.copy(customPrimary = color))

    fun setCustomBackground(color: Color) = update(_state.value.copy(customBackground = color))

    fun refresh() {
        _state.value = readState()
    }
}

private object ThemePersistence {
    fun persist(state: ThemeState) {
        MmkvManager.encodeSettings(AppConfig.PREF_APP_THEME, encodeThemeCode(state))
        MmkvManager.encodeSettings(AppConfig.PREF_THEME_CUSTOM_PRIMARY, encodeColor(state.customPrimary))
        MmkvManager.encodeSettings(AppConfig.PREF_THEME_CUSTOM_BACKGROUND, encodeColor(state.customBackground))
    }
}

private val CustomInkDark = Color(0xFF14161C)
private val CustomInkLight = Color(0xFFF5F6FA)

private fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Picks whichever ink has the stronger measured contrast on [color]. */
private fun contrastInk(color: Color): Color =
    if (contrastRatio(CustomInkDark, color) >= contrastRatio(CustomInkLight, color)) {
        CustomInkDark
    } else {
        CustomInkLight
    }

/** A custom background is treated as dark exactly when it needs light ink. */
private fun isDarkBackground(color: Color): Boolean = contrastInk(color) == CustomInkLight

/**
 * Keeps [color] as close to what the user picked as possible while making it
 * readable on [background]. Uses a measured WCAG contrast ratio instead of a
 * fixed luminance cutoff, so mid-tone and saturated backgrounds stay legible.
 */
private fun readableOn(color: Color, background: Color, minContrast: Float): Color {
    if (contrastRatio(color, background) >= minContrast) return color
    val target = contrastInk(background)
    for (step in 1..20) {
        val candidate = lerpColor(color, target, step / 20f)
        if (contrastRatio(candidate, background) >= minContrast) return candidate
    }
    return target
}

/**
 * Builds a complete Material scheme from the two colors the user chose: the
 * primary accent and the screen background. Secondary and tertiary are tonal
 * variants of the chosen accent (never a different hue), containers and
 * surfaces step away from the background toward the ink, and every on-color
 * is picked by measured contrast so text never disappears on a custom palette.
 */
fun deriveCustomScheme(primary: Color, background: Color): ColorScheme {
    val dark = isDarkBackground(background)
    val onBackground = contrastInk(background)
    // Keep the chosen hue, but lift/darken an accent that would disappear on
    // the chosen background (for example white primary on a white canvas).
    val accent = readableOn(primary, background, 3f)
    val onPrimary = contrastInk(accent)
    val secondary = readableOn(
        if (dark) lerpColor(accent, Color.White, 0.22f) else lerpColor(accent, Color.Black, 0.12f),
        background,
        3f,
    )
    val onSecondary = contrastInk(secondary)
    val tertiary = readableOn(
        if (dark) lerpColor(accent, Color.White, 0.42f) else lerpColor(accent, Color.Black, 0.28f),
        background,
        3f,
    )
    val onTertiary = contrastInk(tertiary)
    val surface = if (dark) lerpColor(background, onBackground, 0.055f)
    else lerpColor(background, Color.White, 0.62f)
    val surfaceLowest = if (dark) lerpColor(background, Color.Black, 0.22f)
    else lerpColor(background, Color.White, 0.78f)
    val surfaceLow = if (dark) lerpColor(background, onBackground, 0.025f)
    else lerpColor(background, Color.White, 0.55f)
    val surfaceMid = if (dark) lerpColor(background, onBackground, 0.07f)
    else lerpColor(background, Color.White, 0.46f)
    val surfaceHigh = if (dark) lerpColor(background, onBackground, 0.11f)
    else lerpColor(background, Color.White, 0.36f)
    val surfaceHighest = if (dark) lerpColor(background, onBackground, 0.15f)
    else lerpColor(background, Color.White, 0.26f)
    val onSurfaceVariant = readableOn(
        lerpColor(onBackground, background, if (dark) 0.28f else 0.24f),
        background,
        4.5f,
    )
    val outline = lerpColor(onBackground, background, 0.42f)
    val outlineVariant = lerpColor(background, onBackground, if (dark) 0.2f else 0.16f)
    val primaryContainer = if (dark) lerpColor(accent, background, 0.62f)
    else lerpColor(accent, Color.White, 0.72f)
    val onPrimaryContainer = if (dark) lerpColor(accent, Color.White, 0.72f)
    else lerpColor(accent, Color.Black, 0.55f)
    val secondaryContainer = if (dark) lerpColor(secondary, background, 0.68f)
    else lerpColor(secondary, Color.White, 0.75f)
    val onSecondaryContainer = if (dark) lerpColor(secondary, Color.White, 0.75f)
    else lerpColor(secondary, Color.Black, 0.6f)
    val tertiaryContainer = if (dark) lerpColor(tertiary, background, 0.66f)
    else lerpColor(tertiary, Color.White, 0.74f)
    val onTertiaryContainer = if (dark) lerpColor(tertiary, Color.White, 0.74f)
    else lerpColor(tertiary, Color.Black, 0.58f)
    val error = if (dark) Color(0xFFFFB4AB) else Color(0xFFBA1A1A)
    val onError = if (dark) Color(0xFF690005) else Color(0xFFFFFFFF)
    val errorContainer = if (dark) Color(0xFF93000A) else Color(0xFFFFDAD6)
    val onErrorContainer = if (dark) Color(0xFFFFDAD6) else Color(0xFF410002)
    val inverseSurface = onBackground
    val inverseOnSurface = background
    val scrim = Color.Black
    return if (dark) darkColorScheme(
        primary = accent, onPrimary = onPrimary,
        primaryContainer = primaryContainer, onPrimaryContainer = onPrimaryContainer,
        secondary = secondary, onSecondary = onSecondary,
        secondaryContainer = secondaryContainer, onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary, onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer, onTertiaryContainer = onTertiaryContainer,
        error = error, errorContainer = errorContainer, onError = onError, onErrorContainer = onErrorContainer,
        background = background, onBackground = onBackground,
        surface = surface, onSurface = onBackground,
        surfaceVariant = surfaceHigh, onSurfaceVariant = onSurfaceVariant,
        outline = outline, outlineVariant = outlineVariant,
        inverseSurface = inverseSurface, inverseOnSurface = inverseOnSurface,
        inversePrimary = accent, scrim = scrim, surfaceTint = accent,
        surfaceContainerLowest = surfaceLowest, surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceMid, surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHighest,
    ) else lightColorScheme(
        primary = accent, onPrimary = onPrimary,
        primaryContainer = primaryContainer, onPrimaryContainer = onPrimaryContainer,
        secondary = secondary, onSecondary = onSecondary,
        secondaryContainer = secondaryContainer, onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary, onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer, onTertiaryContainer = onTertiaryContainer,
        error = error, errorContainer = errorContainer, onError = onError, onErrorContainer = onErrorContainer,
        background = background, onBackground = onBackground,
        surface = surface, onSurface = onBackground,
        surfaceVariant = surfaceHigh, onSurfaceVariant = onSurfaceVariant,
        outline = outline, outlineVariant = outlineVariant,
        inverseSurface = inverseSurface, inverseOnSurface = inverseOnSurface,
        inversePrimary = accent, scrim = scrim, surfaceTint = accent,
        surfaceContainerLowest = surfaceLowest, surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceMid, surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHighest,
    )
}

/**
 * Android 12+ builds its Dynamic schemes directly from Material You. Older
 * releases get the same shape by turning the wallpaper's seed colour into a
 * contrast-tuned scheme instead of falling back to the fixed Aras palette.
 */
fun deriveLegacyDynamicScheme(seed: Color, dark: Boolean): ColorScheme {
    val neutral = if (dark) Color(0xFF141318) else Color(0xFFF8F7FB)
    val background = lerpColor(neutral, seed, if (dark) 0.07f else 0.05f)
    return deriveCustomScheme(seed, background)
}

/**
 * Resolves the palette consumed by the shared components. Both Glass and the
 * flat Normal mode draw accents, hairlines and muted labels from these tokens;
 * a custom or Material You scheme therefore has to tint the Normal palette too,
 * otherwise custom colors only reach Material widgets and the rest of the UI
 * stays Aras blue.
 */
internal fun paletteFor(
    scheme: ColorScheme,
    dark: Boolean,
    liquid: Boolean,
    tinted: Boolean,
): GlassPalette {
    val base = if (liquid) {
        if (dark) DarkLiquidGlassPalette else LightLiquidGlassPalette
    } else {
        if (dark) DarkGlassPalette else LightGlassPalette
    }
    if (!tinted) return base
    val primary = scheme.primary
    val background = scheme.background
    val onBackground = scheme.onBackground
    val railSelectedTop = if (liquid && !dark) lerpColor(primary, Color.Black, 0.18f) else primary
    return base.copy(
        canvas = background,
        glassTop = lerpColor(base.glassTop, primary, if (dark) 0.10f else 0.06f),
        accent = primary,
        sky = lerpColor(primary, Color.White, if (dark) 0.35f else 0.12f),
        chipFill = primary.copy(alpha = if (dark) 0.20f else 0.14f),
        chipText = readableOn(primary, background, 4.5f),
        selectedTop = primary.copy(alpha = if (dark) 0.25f else 0.18f),
        railFill = if (dark) lerpColor(background, onBackground, 0.06f)
        else lerpColor(background, Color.White, 0.62f),
        railBorder = onBackground.copy(alpha = 0.12f),
        // In flat Normal mode the selected pill is filled with the accent, so
        // its label must contrast with the accent. In glass it is a wash/tint
        // and keeps the light/dark ink convention.
        railSelectedTop = railSelectedTop,
        railSelectedText = if (liquid) {
            if (dark) Color.White else lerpColor(primary, Color.Black, 0.5f)
        } else {
            contrastInk(railSelectedTop)
        },
        railText = lerpColor(onBackground, background, 0.2f),
        hairline = onBackground.copy(alpha = 0.12f),
        faint = readableOn(lerpColor(onBackground, background, 0.35f), background, 3.5f),
        glassBorder = onBackground.copy(alpha = 0.14f),
    )
}

data class ResolvedTheme(
    val mode: AppThemeMode,
    val appearance: ThemeAppearance,
    val isDark: Boolean,
    val isDynamic: Boolean,
    val isLiquid: Boolean,
    val colorScheme: ColorScheme,
    val glassPalette: GlassPalette,
)

@Composable
private fun rememberLegacyDynamicSeed(enabled: Boolean): Color? {
    if (!enabled) return null
    val seed by LegacyDynamicColors.seed.collectAsState()
    return seed
}

@Composable
fun rememberResolvedTheme(state: ThemeState): ResolvedTheme {
    val context = LocalContext.current
    val platformDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val legacySeed = rememberLegacyDynamicSeed(state.appearance.isDynamic && !platformDynamic)
    val scheme: ColorScheme = when {
        state.appearance == ThemeAppearance.CUSTOM -> remember(state.customPrimary, state.customBackground) {
            deriveCustomScheme(state.customPrimary, state.customBackground)
        }
        // Dynamic looks the same in both modes: the glass palette tints its
        // panes from this Material You scheme instead of using the fixed Aras one.
        state.appearance.isDynamic && platformDynamic -> {
            if (state.appearance.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        state.appearance.isDynamic && legacySeed != null -> remember(legacySeed, state.appearance.isDark) {
            deriveLegacyDynamicScheme(legacySeed, state.appearance.isDark)
        }
        state.mode == AppThemeMode.GLASS -> {
            if (state.appearance.isDark) GlassDarkColor else GlassLightColor
        }
        state.appearance.isDark -> DarkColor
        else -> LightColor
    }
    val dynamicSchemeActive = state.appearance.isDynamic && (platformDynamic || legacySeed != null)
    val tintedScheme = state.appearance == ThemeAppearance.CUSTOM || dynamicSchemeActive
    val dark = when (state.appearance) {
        ThemeAppearance.CUSTOM -> isDarkBackground(state.customBackground)
        else -> state.appearance.isDark
    }
    val liquid = state.mode == AppThemeMode.GLASS
    val glassPalette = paletteFor(scheme, dark, liquid, tinted = tintedScheme)
    return ResolvedTheme(
        mode = state.mode,
        appearance = state.appearance,
        isDark = dark,
        isDynamic = state.appearance.isDynamic,
        isLiquid = liquid,
        colorScheme = scheme,
        glassPalette = glassPalette,
    )
}

// Latin/English UI text (and the forced Latin digits) uses Inter
// (github.com/rsms/inter, v4.1, OFL-1.1). Persian text uses Dastkhat
// (github.com/dastyar-io/dastkhat-font, OFL-1.1). Compose resolves a FontFamily
// per glyph in list order, so putting Inter first means it wins for every Latin
// glyph it carries while Persian glyphs — which Inter lacks — fall through to
// Dastkhat. Vazirmatn stays last as the per-weight fallback for any rare glyph
// neither Inter nor Dastkhat carries, so nothing renders as tofu.
private val AppFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.dastkhat_regular, FontWeight.Normal),
    Font(R.font.dastkhat_medium, FontWeight.Medium),
    Font(R.font.dastkhat_semibold, FontWeight.SemiBold),
    Font(R.font.dastkhat_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private val defaultTypography = Typography()

val AppTypography = Typography(
    displayLarge = defaultTypography.displayLarge.copy(fontFamily = AppFontFamily),
    displayMedium = defaultTypography.displayMedium.copy(fontFamily = AppFontFamily),
    displaySmall = defaultTypography.displaySmall.copy(fontFamily = AppFontFamily),
    headlineLarge = defaultTypography.headlineLarge.copy(fontFamily = AppFontFamily),
    headlineMedium = defaultTypography.headlineMedium.copy(fontFamily = AppFontFamily),
    headlineSmall = defaultTypography.headlineSmall.copy(fontFamily = AppFontFamily),
    titleLarge = defaultTypography.titleLarge.copy(fontFamily = AppFontFamily),
    titleMedium = defaultTypography.titleMedium.copy(fontFamily = AppFontFamily),
    titleSmall = defaultTypography.titleSmall.copy(fontFamily = AppFontFamily),
    bodyLarge = defaultTypography.bodyLarge.copy(fontFamily = AppFontFamily),
    bodyMedium = defaultTypography.bodyMedium.copy(fontFamily = AppFontFamily),
    bodySmall = defaultTypography.bodySmall.copy(fontFamily = AppFontFamily),
    labelLarge = defaultTypography.labelLarge.copy(fontFamily = AppFontFamily),
    labelMedium = defaultTypography.labelMedium.copy(fontFamily = AppFontFamily),
    labelSmall = defaultTypography.labelSmall.copy(fontFamily = AppFontFamily),
)

@Composable
fun resolveDarkTheme(): Boolean {
    val state by ThemeManager.state.collectAsState()
    return rememberResolvedTheme(state).isDark
}

val LocalDarkTheme = compositionLocalOf { false }

@Composable
private fun animatedColor(target: Color, label: String): Color =
    animateColorAsState(targetValue = target, animationSpec = tween(260), label = label).value

@Composable
private fun animateScheme(target: ColorScheme): ColorScheme = target.copy(
    primary = animatedColor(target.primary, "themePrimary"),
    onPrimary = animatedColor(target.onPrimary, "themeOnPrimary"),
    primaryContainer = animatedColor(target.primaryContainer, "themePrimaryContainer"),
    onPrimaryContainer = animatedColor(target.onPrimaryContainer, "themeOnPrimaryContainer"),
    secondary = animatedColor(target.secondary, "themeSecondary"),
    onSecondary = animatedColor(target.onSecondary, "themeOnSecondary"),
    secondaryContainer = animatedColor(target.secondaryContainer, "themeSecondaryContainer"),
    onSecondaryContainer = animatedColor(target.onSecondaryContainer, "themeOnSecondaryContainer"),
    tertiary = animatedColor(target.tertiary, "themeTertiary"),
    onTertiary = animatedColor(target.onTertiary, "themeOnTertiary"),
    tertiaryContainer = animatedColor(target.tertiaryContainer, "themeTertiaryContainer"),
    onTertiaryContainer = animatedColor(target.onTertiaryContainer, "themeOnTertiaryContainer"),
    error = animatedColor(target.error, "themeError"),
    errorContainer = animatedColor(target.errorContainer, "themeErrorContainer"),
    onError = animatedColor(target.onError, "themeOnError"),
    onErrorContainer = animatedColor(target.onErrorContainer, "themeOnErrorContainer"),
    background = animatedColor(target.background, "themeBackground"),
    onBackground = animatedColor(target.onBackground, "themeOnBackground"),
    surface = animatedColor(target.surface, "themeSurface"),
    onSurface = animatedColor(target.onSurface, "themeOnSurface"),
    surfaceVariant = animatedColor(target.surfaceVariant, "themeSurfaceVariant"),
    onSurfaceVariant = animatedColor(target.onSurfaceVariant, "themeOnSurfaceVariant"),
    outline = animatedColor(target.outline, "themeOutline"),
    outlineVariant = animatedColor(target.outlineVariant, "themeOutlineVariant"),
    inverseSurface = animatedColor(target.inverseSurface, "themeInverseSurface"),
    inverseOnSurface = animatedColor(target.inverseOnSurface, "themeInverseOnSurface"),
    inversePrimary = animatedColor(target.inversePrimary, "themeInversePrimary"),
    scrim = animatedColor(target.scrim, "themeScrim"),
    surfaceTint = animatedColor(target.surfaceTint, "themeSurfaceTint"),
    surfaceContainerLowest = animatedColor(target.surfaceContainerLowest, "themeSurfaceLowest"),
    surfaceContainerLow = animatedColor(target.surfaceContainerLow, "themeSurfaceLow"),
    surfaceContainer = animatedColor(target.surfaceContainer, "themeSurfaceContainer"),
    surfaceContainerHigh = animatedColor(target.surfaceContainerHigh, "themeSurfaceHigh"),
    surfaceContainerHighest = animatedColor(target.surfaceContainerHighest, "themeSurfaceHighest"),
)

@Composable
private fun animateGlassPalette(target: GlassPalette): GlassPalette = target.copy(
    canvas = animatedColor(target.canvas, "glassCanvas"),
    glassTop = animatedColor(target.glassTop, "glassTop"),
    glassBorder = animatedColor(target.glassBorder, "glassBorder"),
    railFill = animatedColor(target.railFill, "glassRailFill"),
    railBorder = animatedColor(target.railBorder, "glassRailBorder"),
    railSelectedTop = animatedColor(target.railSelectedTop, "glassRailSelected"),
    railSelectedText = animatedColor(target.railSelectedText, "glassRailSelectedText"),
    railText = animatedColor(target.railText, "glassRailText"),
    selectedTop = animatedColor(target.selectedTop, "glassSelectedTop"),
    chipFill = animatedColor(target.chipFill, "glassChipFill"),
    chipBorder = animatedColor(target.chipBorder, "glassChipBorder"),
    chipText = animatedColor(target.chipText, "glassChipText"),
    hairline = animatedColor(target.hairline, "glassHairline"),
    faint = animatedColor(target.faint, "glassFaint"),
    accent = animatedColor(target.accent, "glassAccent"),
    sky = animatedColor(target.sky, "glassSky"),
    amber = animatedColor(target.amber, "glassViolet"),
    lit = animatedColor(target.lit, "glassLit"),
    danger = animatedColor(target.danger, "glassDanger"),
    pingGood = animatedColor(target.pingGood, "glassPingGood"),
    pingMid = animatedColor(target.pingMid, "glassPingMid"),
    pingBad = animatedColor(target.pingBad, "glassPingBad"),
    scrim = animatedColor(target.scrim, "glassScrim"),
    sheet = animatedColor(target.sheet, "glassSheet"),
)

@Composable
fun AppTheme(
    content: @Composable () -> Unit
) {
    val state by ThemeManager.state.collectAsState()
    val resolved = rememberResolvedTheme(state)
    val darkTheme = resolved.isDark
    val colorScheme = animateScheme(resolved.colorScheme)
    val snackbarController = rememberAppSnackbarController()

    val isTv = rememberIsTelevision()
    val configuration = LocalConfiguration.current
    val baseDensity = LocalDensity.current
    // Cap the system font scale: oversized user fonts break fixed-height
    // chrome (the 50dp top-bar wordmark, sheet tiles) instead of just making
    // text bigger. A mild cap keeps accessibility without breaking layout.
    //
    // On a TV the density is rebased to the 960dp Leanback design width: a
    // 1080p panel otherwise reports 1920dp, drawing every control at half the
    // physical size a viewer across the room can read. The window width in dp
    // shrinks by the same factor, so the existing layout keeps its proportions.
    val cappedDensity = Density(
        density = if (isTv) baseDensity.density * tvDensityFactor(configuration.screenWidthDp)
        else baseDensity.density,
        fontScale = baseDensity.fontScale.coerceIn(1f, 1.15f)
    )
    // Glass mode gets the solid-canvas liquid-glass palette; the other themes
    // keep the glass top bar and group rail on their own light or dark tokens.
    val glassPalette = animateGlassPalette(resolved.glassPalette)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalDarkTheme provides darkTheme,
        LocalTvMode provides isTv,
        LocalGlassPalette provides glassPalette,
        LocalAppSnackbar provides snackbarController,
        LocalDensity provides cappedDensity
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography
        ) {
            // One flat canvas under every screen: the Glass canvas in Glass mode,
            // the theme background elsewhere. Nothing is layered on top of it.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.background)
            ) {
                AppSnackbarBridge(controller = snackbarController)
                // TV panels overscan: keep every control inside the safe centre.
                Box(
                    modifier = if (isTv) {
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp, vertical = 24.dp)
                    } else {
                        Modifier.fillMaxSize()
                    }
                ) {
                    content()
                }
                AppSnackbarHost(hostState = snackbarController.hostState)
            }
        }
    }
}
