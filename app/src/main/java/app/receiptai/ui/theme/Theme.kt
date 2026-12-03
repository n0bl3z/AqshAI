package app.receiptai.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font as NativeFont
import android.graphics.fonts.FontFamily as NativeFontFamily
import android.graphics.fonts.FontStyle as NativeFontStyle
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.receiptai.R
import java.util.Locale

// Full Material 3 tonal palette from seed #087F5B with a contrasting coral/terracotta tertiary accent
// (used on Android 9-11; Android 12+ uses dynamic wallpaper color).
private val SeedLightColorScheme = lightColorScheme(
    primary = Color(0xFF006B4D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF8EF7CC),
    onPrimaryContainer = Color(0xFF002116),
    secondary = Color(0xFF4B6359),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCDE9DB),
    onSecondaryContainer = Color(0xFF082018),
    tertiary = Color(0xFFC4492D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDAD2),
    onTertiaryContainer = Color(0xFF3E0800),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5FBF6),
    onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF5FBF6),
    onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDBE5DE),
    onSurfaceVariant = Color(0xFF404944),
    surfaceDim = Color(0xFFD5DBD7),
    surfaceBright = Color(0xFFF5FBF6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF5F0),
    surfaceContainer = Color(0xFFE9EFEA),
    surfaceContainerHigh = Color(0xFFE3EAE5),
    surfaceContainerHighest = Color(0xFFDEE4DF),
    outline = Color(0xFF707974),
    outlineVariant = Color(0xFFBFC9C2),
    inverseSurface = Color(0xFF2C322F),
    inverseOnSurface = Color(0xFFECF2ED),
    inversePrimary = Color(0xFF72DAB1),
    scrim = Color(0xFF000000),
)

private val SeedDarkColorScheme = darkColorScheme(
    primary = Color(0xFF72DAB1),
    onPrimary = Color(0xFF003827),
    primaryContainer = Color(0xFF005139),
    onPrimaryContainer = Color(0xFF8EF7CC),
    secondary = Color(0xFFB2CCC0),
    onSecondary = Color(0xFF1E352C),
    secondaryContainer = Color(0xFF344C42),
    onSecondaryContainer = Color(0xFFCDE9DB),
    tertiary = Color(0xFFFFB4A3),
    onTertiary = Color(0xFF641505),
    tertiaryContainer = Color(0xFF932D17),
    onTertiaryContainer = Color(0xFFFFDAD2),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1512),
    onBackground = Color(0xFFDEE4DF),
    surface = Color(0xFF0F1512),
    onSurface = Color(0xFFDEE4DF),
    surfaceVariant = Color(0xFF404944),
    onSurfaceVariant = Color(0xFFBFC9C2),
    surfaceDim = Color(0xFF0F1512),
    surfaceBright = Color(0xFF343B37),
    surfaceContainerLowest = Color(0xFF090F0D),
    surfaceContainerLow = Color(0xFF171D1A),
    surfaceContainer = Color(0xFF1B211E),
    surfaceContainerHigh = Color(0xFF252B28),
    surfaceContainerHighest = Color(0xFF303633),
    outline = Color(0xFF89938D),
    outlineVariant = Color(0xFF404944),
    inverseSurface = Color(0xFFDEE4DF),
    inverseOnSurface = Color(0xFF2C322F),
    inversePrimary = Color(0xFF006B4D),
    scrim = Color(0xFF000000),
)

/** Semantic accents derived strictly from the active Material You / M3 ColorScheme. */
@Immutable
data class ReceiptExtraColors(
    val income: Color,
    val incomeContainer: Color,
    val onIncomeContainer: Color,
    val expense: Color,
    val expenseContainer: Color,
    val onExpenseContainer: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningOutline: Color,
)

private fun ColorScheme.toExtraColors(): ReceiptExtraColors = ReceiptExtraColors(
    income = primary,
    incomeContainer = primaryContainer,
    onIncomeContainer = onPrimaryContainer,
    expense = error,
    expenseContainer = errorContainer,
    onExpenseContainer = onErrorContainer,
    warningContainer = tertiaryContainer,
    onWarningContainer = onTertiaryContainer,
    warningOutline = tertiary,
)

val LocalReceiptColors = staticCompositionLocalOf { SeedLightColorScheme.toExtraColors() }

val ManropeFontFamily = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)

/**
 * Distinct per-role Roboto Flex variable families, cached once per process.
 *
 * On Android 10+ (API 29+), we build each role directly through [android.graphics.fonts.Font.Builder]
 * and [Typeface.CustomFallbackBuilder] so the variable axes (`wght`, `wdth`, `opsz`, `GRAD`) are baked
 * natively into minikin/HarfBuzz and cannot be dropped by OEM `Paint.setFontVariationSettings` hooks
 * (which caused the thin-display bug on HyperOS). On API 28, Compose's [FontVariation.Settings] is used.
 */
@Immutable
data class AqshTypeVoices(
    val displayHero: FontFamily,      // wght 900, wdth 74, opsz 64, GRAD 40 (giant condensed heavy money)
    val displayMedium: FontFamily,    // wght 850, wdth 80, opsz 44, GRAD 20 (account/section giant numerals)
    val displaySmall: FontFamily,     // wght 800, wdth 86, opsz 32, GRAD 10 (compact hero numerals)
    val currencySuffix: FontFamily,   // wght 500, wdth 95, opsz 20, GRAD 0  (lighter currency symbol next to money)
    val headlineLarge: FontFamily,    // wght 800, wdth 110, opsz 40, GRAD 0 (wide bold screen titles)
    val headlineMedium: FontFamily,   // wght 750, wdth 106, opsz 28, GRAD 0 (bold bar/section headers)
    val headlineSmall: FontFamily,    // wght 750, wdth 104, opsz 22, GRAD 0 (sheet/card headings)
    val titleLarge: FontFamily,       // wght 700, wdth 100, opsz 20, GRAD 0
    val titleMedium: FontFamily,      // wght 650, wdth 100, opsz 16, GRAD 0
    val titleSmall: FontFamily,       // wght 600, wdth 100, opsz 14, GRAD 0
    val eyebrowLabel: FontFamily,     // wght 600, wdth 106, opsz 12, GRAD 0 (tracked eyebrows & controls)
)

@OptIn(ExperimentalTextApi::class)
private fun buildRobotoFlexFamily(
    context: Context,
    wght: Int,
    wdth: Float,
    opsz: Float,
    grad: Int = 0,
): FontFamily {
    val clampedWght = wght.coerceIn(100, 1000)
    val clampedWdth = wdth.coerceIn(25f, 151f)
    val clampedOpsz = opsz.coerceIn(8f, 144f)
    val clampedGrad = grad.coerceIn(-200, 150)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val nativeTypeface = runCatching {
            val axes = String.format(
                Locale.US,
                "'wght' %d, 'wdth' %.1f, 'opsz' %.1f, 'GRAD' %d",
                clampedWght,
                clampedWdth,
                clampedOpsz,
                clampedGrad,
            )
            val font = NativeFont.Builder(context.resources, R.font.roboto_flex)
                .setWeight(clampedWght)
                .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                .setFontVariationSettings(axes)
                .build()
            val family = NativeFontFamily.Builder(font).build()
            Typeface.CustomFallbackBuilder(family)
                .setStyle(NativeFontStyle(clampedWght, NativeFontStyle.FONT_SLANT_UPRIGHT))
                .build()
        }.getOrNull()
        if (nativeTypeface != null) {
            return FontFamily(nativeTypeface)
        }
    }

    return FontFamily(
        Font(
            resId = R.font.roboto_flex,
            weight = FontWeight(clampedWght),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(clampedWght),
                FontVariation.width(clampedWdth),
                FontVariation.Setting("opsz", clampedOpsz),
                FontVariation.grade(clampedGrad),
            ),
        ),
    )
}

private object TypeCache {
    @Volatile var voices: AqshTypeVoices? = null
    @Volatile var typography: Typography? = null

    fun get(context: Context): Pair<AqshTypeVoices, Typography> {
        val v = voices
        val t = typography
        if (v != null && t != null) return v to t
        return synchronized(this) {
            val existingV = voices
            val existingT = typography
            if (existingV != null && existingT != null) {
                existingV to existingT
            } else {
                val appCtx = context.applicationContext
                val builtVoices = AqshTypeVoices(
                    displayHero = buildRobotoFlexFamily(appCtx, wght = 900, wdth = 74f, opsz = 64f, grad = 40),
                    displayMedium = buildRobotoFlexFamily(appCtx, wght = 850, wdth = 80f, opsz = 44f, grad = 20),
                    displaySmall = buildRobotoFlexFamily(appCtx, wght = 800, wdth = 86f, opsz = 32f, grad = 10),
                    currencySuffix = buildRobotoFlexFamily(appCtx, wght = 500, wdth = 95f, opsz = 20f, grad = 0),
                    headlineLarge = buildRobotoFlexFamily(appCtx, wght = 800, wdth = 110f, opsz = 40f, grad = 0),
                    headlineMedium = buildRobotoFlexFamily(appCtx, wght = 750, wdth = 106f, opsz = 28f, grad = 0),
                    headlineSmall = buildRobotoFlexFamily(appCtx, wght = 750, wdth = 104f, opsz = 22f, grad = 0),
                    titleLarge = buildRobotoFlexFamily(appCtx, wght = 700, wdth = 100f, opsz = 20f, grad = 0),
                    titleMedium = buildRobotoFlexFamily(appCtx, wght = 650, wdth = 100f, opsz = 16f, grad = 0),
                    titleSmall = buildRobotoFlexFamily(appCtx, wght = 600, wdth = 100f, opsz = 14f, grad = 0),
                    eyebrowLabel = buildRobotoFlexFamily(appCtx, wght = 600, wdth = 106f, opsz = 12f, grad = 0),
                )
                val builtTypography = Typography(
                    displayLarge = TextStyle(
                        fontFamily = builtVoices.displayHero,
                        fontWeight = FontWeight(900),
                        fontSize = 52.sp,
                        lineHeight = 56.sp,
                        letterSpacing = (-1.5).sp,
                        fontFeatureSettings = "tnum",
                    ),
                    displayMedium = TextStyle(
                        fontFamily = builtVoices.displayMedium,
                        fontWeight = FontWeight(850),
                        fontSize = 38.sp,
                        lineHeight = 42.sp,
                        letterSpacing = (-1.0).sp,
                        fontFeatureSettings = "tnum",
                    ),
                    displaySmall = TextStyle(
                        fontFamily = builtVoices.displaySmall,
                        fontWeight = FontWeight(800),
                        fontSize = 30.sp,
                        lineHeight = 34.sp,
                        letterSpacing = (-0.6).sp,
                        fontFeatureSettings = "tnum",
                    ),
                    headlineLarge = TextStyle(
                        fontFamily = builtVoices.headlineLarge,
                        fontWeight = FontWeight(800),
                        fontSize = 34.sp,
                        lineHeight = 38.sp,
                        letterSpacing = (-0.6).sp,
                    ),
                    headlineMedium = TextStyle(
                        fontFamily = builtVoices.headlineMedium,
                        fontWeight = FontWeight(750),
                        fontSize = 26.sp,
                        lineHeight = 31.sp,
                        letterSpacing = (-0.3).sp,
                    ),
                    headlineSmall = TextStyle(
                        fontFamily = builtVoices.headlineSmall,
                        fontWeight = FontWeight(750),
                        fontSize = 22.sp,
                        lineHeight = 27.sp,
                        letterSpacing = (-0.1).sp,
                    ),
                    titleLarge = TextStyle(
                        fontFamily = builtVoices.titleLarge,
                        fontWeight = FontWeight(700),
                        fontSize = 20.sp,
                        lineHeight = 25.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    titleMedium = TextStyle(
                        fontFamily = builtVoices.titleMedium,
                        fontWeight = FontWeight(650),
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                    ),
                    titleSmall = TextStyle(
                        fontFamily = builtVoices.titleSmall,
                        fontWeight = FontWeight(600),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    ),
                    bodyLarge = TextStyle(
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                    ),
                    bodyMedium = TextStyle(
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    ),
                    bodySmall = TextStyle(
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    ),
                    labelLarge = TextStyle(
                        fontFamily = builtVoices.eyebrowLabel,
                        fontWeight = FontWeight(600),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        letterSpacing = 0.25.sp,
                    ),
                    labelMedium = TextStyle(
                        fontFamily = builtVoices.eyebrowLabel,
                        fontWeight = FontWeight(600),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        letterSpacing = 0.55.sp,
                    ),
                    labelSmall = TextStyle(
                        fontFamily = builtVoices.eyebrowLabel,
                        fontWeight = FontWeight(600),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        letterSpacing = 0.75.sp,
                    ),
                )
                voices = builtVoices
                typography = builtTypography
                builtVoices to builtTypography
            }
        }
    }
}

private val FallbackVoices = AqshTypeVoices(
    displayHero = ManropeFontFamily,
    displayMedium = ManropeFontFamily,
    displaySmall = ManropeFontFamily,
    currencySuffix = ManropeFontFamily,
    headlineLarge = ManropeFontFamily,
    headlineMedium = ManropeFontFamily,
    headlineSmall = ManropeFontFamily,
    titleLarge = ManropeFontFamily,
    titleMedium = ManropeFontFamily,
    titleSmall = ManropeFontFamily,
    eyebrowLabel = ManropeFontFamily,
)

val LocalAqshTypeVoices = staticCompositionLocalOf { FallbackVoices }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReceiptAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val (voices, typography) = remember(context) { TypeCache.get(context) }
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> SeedDarkColorScheme
        else -> SeedLightColorScheme
    }

    CompositionLocalProvider(
        LocalReceiptColors provides colorScheme.toExtraColors(),
        LocalAqshTypeVoices provides voices,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = typography,
            content = content,
        )
    }
}

object ReceiptTheme {
    val extraColors: ReceiptExtraColors
        @Composable get() = LocalReceiptColors.current

    val voices: AqshTypeVoices
        @Composable get() = LocalAqshTypeVoices.current
}
