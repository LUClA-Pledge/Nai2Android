package cn.sta1n.nai2android

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

const val THEME_MODE_SYSTEM = "system"
const val THEME_MODE_LIGHT = "light"
const val THEME_MODE_DARK = "dark"

const val THEME_PRESET_STUDIO = "studio"
const val THEME_PRESET_INDIGO = "indigo"
const val THEME_PRESET_EMERALD = "emerald"
const val THEME_PRESET_CORAL = "coral"
const val THEME_PRESET_AMBER = "amber"
const val THEME_PRESET_VIOLET = "violet"
const val THEME_PRESET_DYNAMIC = "dynamic"

/**
 * 视觉基调：Editorial Studio 轻盈画室风（对齐 GptImagePlayground）。
 * 用柔和的层级底色差替代满屏硬线框，只在核心操作与收藏/状态处保留克制的高饱和点缀。
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF111216),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8EAEE),
    onPrimaryContainer = Color(0xFF111216),
    secondary = Color(0xFFD95D48),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFDECE8),
    onSecondaryContainer = Color(0xFF6B2316),
    tertiary = Color(0xFF4F5FEF),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF111216),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111216),
    surfaceVariant = Color(0xFFEEEFF3),
    onSurfaceVariant = Color(0xFF666D7A),
    surfaceTint = Color(0xFF111216),
    outline = Color(0xFFDCE0E6),
    outlineVariant = Color(0xFFECEEF2),
    error = Color(0xFFC0392B),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE3E0),
    onErrorContainer = Color(0xFF5A1810)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF0F2F5),
    onPrimary = Color(0xFF111216),
    primaryContainer = Color(0xFF252833),
    onPrimaryContainer = Color(0xFFF0F2F5),
    secondary = Color(0xFFEC8472),
    onSecondary = Color(0xFF43160E),
    secondaryContainer = Color(0xFF522820),
    onSecondaryContainer = Color(0xFFFDE0DA),
    tertiary = Color(0xFF8C9AFF),
    onTertiary = Color(0xFF141E55),
    background = Color(0xFF0A0B0F),
    onBackground = Color(0xFFECEEF2),
    surface = Color(0xFF14161D),
    onSurface = Color(0xFFECEEF2),
    surfaceVariant = Color(0xFF1D202A),
    onSurfaceVariant = Color(0xFF949CA8),
    surfaceTint = Color(0xFFF0F2F5),
    outline = Color(0xFF2D313D),
    outlineVariant = Color(0xFF222530),
    error = Color(0xFFFF9C90),
    onError = Color(0xFF5A1810),
    errorContainer = Color(0xFF5A2420),
    onErrorContainer = Color(0xFFFFDAD4)
)

private val StudioShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp)
)

data class ThemePresetMeta(
    val id: String,
    val label: String,
    val seedColor: Color
)

val THEME_COLOR_PRESETS = listOf(
    ThemePresetMeta(THEME_PRESET_STUDIO, "画室黑白", Color(0xFF111216)),
    ThemePresetMeta(THEME_PRESET_INDIGO, "静谧靛蓝", Color(0xFF4F5FEF)),
    ThemePresetMeta(THEME_PRESET_EMERALD, "森野翠绿", Color(0xFF1E8E6E)),
    ThemePresetMeta(THEME_PRESET_CORAL, "珊瑚朱红", Color(0xFFD95D48)),
    ThemePresetMeta(THEME_PRESET_AMBER, "暖阳琥珀", Color(0xFFD97706)),
    ThemePresetMeta(THEME_PRESET_VIOLET, "暮光紫罗兰", Color(0xFF7C3AED))
)

private fun seededColorScheme(seed: Color, darkTheme: Boolean): ColorScheme {
    val onSeedLight = if (seed.luminance() > 0.55f) Color(0xFF111216) else Color(0xFFFFFFFF)
    return if (!darkTheme) {
        val primary = lerp(seed, Color(0xFF111216), 0.12f)
        val primaryContainer = lerp(seed, Color(0xFFFFFFFF), 0.84f)
        val onPrimaryContainer = lerp(seed, Color(0xFF111216), 0.58f)
        val background = lerp(Color(0xFFF6F7F9), seed, 0.025f)
        val surfaceVariant = lerp(Color(0xFFEEEFF3), seed, 0.05f)
        lightColorScheme(
            primary = primary,
            onPrimary = onSeedLight,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = lerp(seed, Color(0xFFD95D48), 0.45f),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = lerp(seed, Color(0xFFFFFFFF), 0.88f),
            onSecondaryContainer = onPrimaryContainer,
            tertiary = seed,
            onTertiary = onSeedLight,
            background = background,
            onBackground = Color(0xFF111216),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF111216),
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = Color(0xFF606774),
            surfaceTint = primary,
            outline = lerp(Color(0xFFDCE0E6), seed, 0.12f),
            outlineVariant = lerp(Color(0xFFECEEF2), seed, 0.08f),
            error = Color(0xFFC0392B),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFBE3E0),
            onErrorContainer = Color(0xFF5A1810)
        )
    } else {
        val primary = lerp(seed, Color(0xFFFFFFFF), 0.36f)
        val onPrimary = if (primary.luminance() > 0.45f) Color(0xFF111216) else Color(0xFFFFFFFF)
        val primaryContainer = lerp(seed, Color(0xFF14161D), 0.72f)
        val onPrimaryContainer = lerp(seed, Color(0xFFFFFFFF), 0.85f)
        val background = lerp(Color(0xFF0A0B0F), seed, 0.04f)
        val surface = lerp(Color(0xFF14161D), seed, 0.045f)
        val surfaceVariant = lerp(Color(0xFF1D202A), seed, 0.07f)
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = lerp(seed, Color(0xFFEC8472), 0.45f),
            onSecondary = Color(0xFF1A1010),
            secondaryContainer = lerp(seed, Color(0xFF1D202A), 0.72f),
            onSecondaryContainer = onPrimaryContainer,
            tertiary = lerp(seed, Color(0xFFFFFFFF), 0.25f),
            onTertiary = Color(0xFF111216),
            background = background,
            onBackground = Color(0xFFECEEF2),
            surface = surface,
            onSurface = Color(0xFFECEEF2),
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = Color(0xFF9AA2B0),
            surfaceTint = primary,
            outline = lerp(Color(0xFF2D313D), seed, 0.15f),
            outlineVariant = lerp(Color(0xFF222530), seed, 0.10f),
            error = Color(0xFFFF9C90),
            onError = Color(0xFF5A1810),
            errorContainer = Color(0xFF5A2420),
            onErrorContainer = Color(0xFFFFDAD4)
        )
    }
}

/** 全局共享的 HazeState，用于顶部通知与底部悬浮条的局部实时背景模糊。 */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

@Composable
fun Nai2Theme(
    themeMode: String = THEME_MODE_SYSTEM,
    oledPureBlack: Boolean = false,
    colorPreset: String = THEME_PRESET_STUDIO,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        THEME_MODE_LIGHT -> false
        THEME_MODE_DARK -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val baseScheme = when {
        colorPreset == THEME_PRESET_DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        colorPreset == THEME_PRESET_STUDIO -> {
            if (darkTheme) DarkColors else LightColors
        }
        else -> {
            val presetSeed = THEME_COLOR_PRESETS.firstOrNull { it.id == colorPreset }?.seedColor
            if (presetSeed != null) {
                seededColorScheme(presetSeed, darkTheme)
            } else {
                if (darkTheme) DarkColors else LightColors
            }
        }
    }
    val colorScheme = if (darkTheme && oledPureBlack) {
        baseScheme.copy(
            background = Color(0xFF000000),
            surface = Color(0xFF000000),
            surfaceVariant = Color(0xFF141417),
            primaryContainer = lerp(baseScheme.primaryContainer, Color(0xFF16161B), 0.55f),
            onPrimaryContainer = Color(0xFFF0F2F5),
            secondaryContainer = lerp(baseScheme.secondaryContainer, Color(0xFF16161B), 0.55f),
            onSecondaryContainer = Color(0xFFECEEF2),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF08080A),
            surfaceContainer = Color(0xFF0D0D10),
            surfaceContainerHigh = Color(0xFF141417),
            surfaceContainerHighest = Color(0xFF1C1C20),
            outline = Color(0xFF2A2A30),
            outlineVariant = Color(0xFF1C1C22)
        )
    } else {
        baseScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        shapes = StudioShapes,
        content = content
    )
}
