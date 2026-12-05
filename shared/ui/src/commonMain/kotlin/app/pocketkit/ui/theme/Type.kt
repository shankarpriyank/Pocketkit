package app.pocketkit.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pocketkit.ui.generated.Res
import app.pocketkit.ui.generated.bricolage_grotesque
import app.pocketkit.ui.generated.figtree
import app.pocketkit.ui.generated.jetbrains_mono
import org.jetbrains.compose.resources.Font

/**
 * The design's type scale: Bricolage Grotesque for display and titles, Figtree for everything else,
 * JetBrains Mono for code, hashes and passwords. The fonts are variable, so each weight is an instance.
 */
@Immutable
data class PkType(
    val display: FontFamily,
    val body: FontFamily,
    val mono: FontFamily,
) {
    /** Display 34 · Bricolage ExtraBold. */
    val displayLarge = TextStyle(fontFamily = display, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, letterSpacing = (-0.02).em, lineHeight = 38.sp)

    /** The app name in the home header. */
    val brand = TextStyle(fontFamily = display, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, letterSpacing = (-0.02).em)

    /** Big numbers in metric tiles. */
    val metric = TextStyle(fontFamily = display, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = (-0.02).em, lineHeight = 32.sp)

    /** Done headline: "77% smaller". */
    val headline = TextStyle(fontFamily = display, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, letterSpacing = (-0.02).em, lineHeight = 34.sp)

    /** Screen title 20 · Bricolage Bold. */
    val screenTitle = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp)

    /** Large page title (Browse, Recent, Favourites). */
    val pageTitle = TextStyle(fontFamily = display, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = (-0.02).em, lineHeight = 32.sp)

    /** Section 18 · Bricolage Bold. */
    val section = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = (-0.01).em, lineHeight = 22.sp)

    /** Sheet and dialog titles. */
    val sheetTitle = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.01).em, lineHeight = 26.sp)

    /** Row title 16 · Figtree SemiBold. */
    val rowTitle = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp)

    val bodyStrong = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp)

    /** Body 15 · Figtree Regular, ink 2, for descriptions and help text. */
    val body15 = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp)

    val label = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)

    val button = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)

    val buttonLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp)

    val chip = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)

    val link = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp)

    /** Caption 13 · Figtree, ink 3, for sizes, dates and counts. */
    val caption = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp)

    val small = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp)

    /** Uppercase card labels: "OPTIONS". */
    val overline = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 0.07.em, lineHeight = 15.sp)

    /** Mono 14 · JetBrains Mono. */
    val mono14 = TextStyle(fontFamily = mono, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp)

    /** The generated password. */
    val monoLarge = TextStyle(fontFamily = mono, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 30.sp)

    val material = Typography(
        bodyLarge = body15.copy(fontSize = 16.sp),
        bodyMedium = body15,
        bodySmall = caption,
        labelLarge = button,
        labelMedium = chip,
        labelSmall = small,
        titleLarge = screenTitle,
        titleMedium = rowTitle,
        titleSmall = bodyStrong,
        headlineSmall = sheetTitle,
        headlineMedium = pageTitle,
        headlineLarge = displayLarge,
    )
}

val LocalPkType = staticCompositionLocalOf<PkType> { error("PkTheme is missing") }

@Composable
fun rememberPkType(): PkType {
    fun weights(range: IntRange) = range.step(100)
    val display = FontFamily(
        weights(600..800).map { w ->
            Font(Res.font.bricolage_grotesque, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", 24f)))
        },
    )
    val body = FontFamily(
        weights(400..800).map { w ->
            Font(Res.font.figtree, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
        },
    )
    val mono = FontFamily(
        weights(400..600).map { w ->
            Font(Res.font.jetbrains_mono, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
        },
    )
    return PkType(display, body, mono)
}
