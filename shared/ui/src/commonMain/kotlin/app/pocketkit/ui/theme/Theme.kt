package app.pocketkit.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import app.pocketkit.registry.Category

/** Pocketkit's colour tokens, straight from the approved foundations board. */
@Immutable
data class PkColors(
    val isDark: Boolean,
    /** Warm cream page background. */
    val paper: Color,
    /** Cards. */
    val surface: Color,
    /** Tracks, segmented-control wells, quiet fills. */
    val surface2: Color,
    /** Text fields. */
    val field: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    /** Terracotta: Pocketkit's own colour, for the logo, links and app-wide actions. */
    val accent: Color,
    /** Soft accent fill behind the selected nav item. */
    val accentTint: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    /** Hairline borders. */
    val line: Color,
    /** Stronger borders: unselected switches, text boxes. */
    val line2: Color,
    /** Dividers inside cards. */
    val divider: Color,
    val shadow: Color,
    val scrim: Color,
)

/** A category's colour pair: a strong tone for icons and the main button, a soft tint for tiles. */
@Immutable
data class CategoryColors(val tone: Color, val tint: Color, val onTone: Color)

val LightColors = PkColors(
    isDark = false,
    paper = Color(0xFFFAF5EE),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF3ECE3),
    field = Color(0xFFFFFFFF),
    ink = Color(0xFF2A211C),
    ink2 = Color(0xFF54483F),
    ink3 = Color(0xFF73665B),
    accent = Color(0xFFBF4520),
    accentTint = Color(0xFFFBE6DC),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF1F7A4A),
    warning = Color(0xFF8A5A00),
    danger = Color(0xFFC42B1C),
    line = Color(0x242A211C), // rgba(42,33,28,0.14)
    line2 = Color(0x472A211C), // rgba(42,33,28,0.28)
    divider = Color(0x1A2A211C), // rgba(42,33,28,0.10)
    shadow = Color(0x1A5A3214), // rgba(90,50,20,0.10)
    scrim = Color(0x662A211C),
)

val DarkColors = PkColors(
    isDark = true,
    paper = Color(0xFF161311),
    surface = Color(0xFF211D1A),
    surface2 = Color(0xFF2B2622),
    field = Color(0xFF1B1815),
    ink = Color(0xFFF3EDE6),
    ink2 = Color(0xFFD2C9BF),
    ink3 = Color(0xFFAA9F94),
    accent = Color(0xFFFF8A5C),
    accentTint = Color(0xFF3A2219),
    onAccent = Color(0xFF161311),
    success = Color(0xFF5FD39A),
    warning = Color(0xFFF2C14E),
    danger = Color(0xFFFF7A6E),
    line = Color(0x1FFFF0E1), // rgba(255,240,225,0.12)
    line2 = Color(0x42FFF0E1), // rgba(255,240,225,0.26)
    divider = Color(0x1AFFF0E1),
    shadow = Color(0x73000000), // rgba(0,0,0,0.45)
    scrim = Color(0x8C000000),
)

private val lightCategories = mapOf(
    Category.Images to (0xFF3B5BDB to 0xFFE7EBFB),
    Category.Pdf to (0xFFC92A2A to 0xFFF9E5E5),
    Category.Developer to (0xFF6741D9 to 0xFFEDE8FA),
    Category.Text to (0xFF946200 to 0xFFF2ECE0),
    Category.Data to (0xFF4D7C0F to 0xFFEAEFE2),
    Category.Media to (0xFF9C36B5 to 0xFFF3E7F6),
    Category.Utilities to (0xFFC2410C to 0xFFF8E8E2),
    Category.Design to (0xFFC2255C to 0xFFF8E5EB),
    Category.Security to (0xFF0B7285 to 0xFFE2EEF0),
    Category.Files to (0xFF237032 to 0xFFE5EEE6),
    Category.Social to (0xFF1971C2 to 0xFFE3EEF8),
    Category.Business to (0xFF8B5E34 to 0xFFF1ECE7),
).mapValues { (_, v) -> CategoryColors(Color(v.first), Color(v.second), Color.White) }

private val darkCategories = mapOf(
    Category.Images to (0xFF91A7FF to 0xFF373948),
    Category.Pdf to (0xFFFF8F8F to 0xFF4D3431),
    Category.Developer to (0xFFB197FC to 0xFF3E3547),
    Category.Text to (0xFFFFD43B to 0xFF4D4221),
    Category.Data to (0xFFA9E34B to 0xFF3C4524),
    Category.Media to (0xFFE599F7 to 0xFF483646),
    Category.Utilities to (0xFFFFA94D to 0xFF4D3924),
    Category.Design to (0xFFFAA2C1 to 0xFF4C383B),
    Category.Security to (0xFF66D9E8 to 0xFF2F4343),
    Category.Files to (0xFF69DB7C to 0xFF2F432E),
    Category.Social to (0xFF74C0FC to 0xFF323E47),
    Category.Business to (0xFFE0B98A to 0xFF473C30),
).mapValues { (_, v) -> CategoryColors(Color(v.first), Color(v.second), Color(0xFF161311)) }

val LocalPkColors = staticCompositionLocalOf { LightColors }

object Pk {
    val colors: PkColors
        @Composable get() = LocalPkColors.current

    val type: PkType
        @Composable get() = LocalPkType.current

    @Composable
    fun category(category: Category): CategoryColors =
        (if (colors.isDark) darkCategories else lightCategories).getValue(category)
}

enum class ThemeMode { System, Light, Dark }

@Composable
fun PkTheme(mode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val colors = if (dark) DarkColors else LightColors
    val type = rememberPkType()
    val material = if (dark) {
        darkColorScheme(
            primary = colors.accent, onPrimary = colors.onAccent, background = colors.paper, onBackground = colors.ink,
            surface = colors.surface, onSurface = colors.ink, surfaceVariant = colors.surface2, onSurfaceVariant = colors.ink2,
            surfaceContainerLow = colors.surface, surfaceContainer = colors.surface, surfaceContainerHigh = colors.surface,
            outline = colors.line2, outlineVariant = colors.line, error = colors.danger, scrim = colors.scrim,
        )
    } else {
        lightColorScheme(
            primary = colors.accent, onPrimary = colors.onAccent, background = colors.paper, onBackground = colors.ink,
            surface = colors.surface, onSurface = colors.ink, surfaceVariant = colors.surface2, onSurfaceVariant = colors.ink2,
            surfaceContainerLow = colors.surface, surfaceContainer = colors.surface, surfaceContainerHigh = colors.surface,
            outline = colors.line2, outlineVariant = colors.line, error = colors.danger, scrim = colors.scrim,
        )
    }
    CompositionLocalProvider(LocalPkColors provides colors, LocalPkType provides type) {
        MaterialTheme(colorScheme = material, typography = type.material, content = content)
    }
}
