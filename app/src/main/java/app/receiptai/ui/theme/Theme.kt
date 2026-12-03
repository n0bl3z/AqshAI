package app.receiptai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.receiptai.R

// Exact WCAG AA (>= 4.5:1) Deep Emerald / Mint Emerald Fintech Palette
val BrandPrimaryLight = Color(0xFF087F5B)
val OnBrandLight = Color(0xFFFFFFFF)
val AccentSoftLight = Color(0xFFE6F4EE)
val OnAccentSoftLight = Color(0xFF065F46)
val CanvasLight = Color(0xFFF5F7F6)
val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceElevatedLight = Color(0xFFEDF2F0)
val OutlineSubtleLight = Color(0xFFE2E8E5)
val OutlineStrongLight = Color(0xFFC5D0CB)
val TextPrimaryLight = Color(0xFF111917)
val TextSecondaryLight = Color(0xFF4F5D58)
val SpentRedLight = Color(0xFFC92A2A)
val DangerSoftLight = Color(0xFFFDECEC)
val DangerTextLight = Color(0xFFB91C1C)
val WarningBgLight = Color(0xFFFFF4E5)
val WarningStrokeLight = Color(0xFFD97706)
val WarningTextLight = Color(0xFF92400E)
val ProgressTrackLight = Color(0xFFE4EAE7)

val BrandPrimaryDark = Color(0xFF34D399)
val OnBrandDark = Color(0xFF04261B)
val AccentSoftDark = Color(0xFF133329)
val OnAccentSoftDark = Color(0xFFA7F3D0)
val CanvasDark = Color(0xFF0E1312)
val SurfaceDark = Color(0xFF171E1C)
val SurfaceElevatedDark = Color(0xFF212B28)
val OutlineSubtleDark = Color(0xFF293531)
val OutlineStrongDark = Color(0xFF3E4E48)
val TextPrimaryDark = Color(0xFFF1F5F3)
val TextSecondaryDark = Color(0xFF9BA8A3)
val SpentRedDark = Color(0xFFFF7B7B)
val DangerSoftDark = Color(0xFF3A191B)
val DangerTextDark = Color(0xFFFCA5A5)
val WarningBgDark = Color(0xFF382610)
val WarningStrokeDark = Color(0xFFF59E0B)
val WarningTextDark = Color(0xFFFCD34D)
val ProgressTrackDark = Color(0xFF293430)

@Immutable
data class ReceiptExtraColors(
    val incomeGreen: Color,
    val spentRed: Color,
    val dangerBg: Color,
    val dangerText: Color,
    val warningBg: Color,
    val warningStroke: Color,
    val warningText: Color,
    val outlineSubtle: Color,
    val progressTrack: Color,
    val tileBlueBg: Color,
    val tileBlueFg: Color,
    val tilePurpleBg: Color,
    val tilePurpleFg: Color,
    val tileAmberBg: Color,
    val tileAmberFg: Color,
    val tileSlateBg: Color,
    val tileSlateFg: Color,
)

private val LightExtraColors = ReceiptExtraColors(
    incomeGreen = BrandPrimaryLight,
    spentRed = SpentRedLight,
    dangerBg = DangerSoftLight,
    dangerText = DangerTextLight,
    warningBg = WarningBgLight,
    warningStroke = WarningStrokeLight,
    warningText = WarningTextLight,
    outlineSubtle = OutlineSubtleLight,
    progressTrack = ProgressTrackLight,
    tileBlueBg = Color(0xFFEAF2FF),
    tileBlueFg = Color(0xFF1D4ED8),
    tilePurpleBg = Color(0xFFF3EEFF),
    tilePurpleFg = Color(0xFF6D28D9),
    tileAmberBg = Color(0xFFFEF3E2),
    tileAmberFg = Color(0xFFB45309),
    tileSlateBg = Color(0xFFEEF2F1),
    tileSlateFg = Color(0xFF33413C),
)

private val DarkExtraColors = ReceiptExtraColors(
    incomeGreen = BrandPrimaryDark,
    spentRed = SpentRedDark,
    dangerBg = DangerSoftDark,
    dangerText = DangerTextDark,
    warningBg = WarningBgDark,
    warningStroke = WarningStrokeDark,
    warningText = WarningTextDark,
    outlineSubtle = OutlineSubtleDark,
    progressTrack = ProgressTrackDark,
    tileBlueBg = Color(0xFF17253D),
    tileBlueFg = Color(0xFF93C5FD),
    tilePurpleBg = Color(0xFF261C3D),
    tilePurpleFg = Color(0xFFC4B5FD),
    tileAmberBg = Color(0xFF332412),
    tileAmberFg = Color(0xFFFCD34D),
    tileSlateBg = Color(0xFF222B28),
    tileSlateFg = Color(0xFFC7D3CE),
)

val LocalReceiptColors = staticCompositionLocalOf { LightExtraColors }

private val LightColorScheme = lightColorScheme(
    primary = BrandPrimaryLight,
    onPrimary = OnBrandLight,
    primaryContainer = AccentSoftLight,
    onPrimaryContainer = OnAccentSoftLight,
    secondary = BrandPrimaryLight,
    onSecondary = OnBrandLight,
    secondaryContainer = SurfaceElevatedLight,
    onSecondaryContainer = TextPrimaryLight,
    error = SpentRedLight,
    onError = Color.White,
    errorContainer = DangerSoftLight,
    onErrorContainer = DangerTextLight,
    background = CanvasLight,
    onBackground = TextPrimaryLight,
    surface = SurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = SurfaceElevatedLight,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = SurfaceLight,
    surfaceContainerLow = CanvasLight,
    surfaceContainer = SurfaceLight,
    surfaceContainerHigh = SurfaceElevatedLight,
    surfaceContainerHighest = SurfaceElevatedLight,
    outline = OutlineStrongLight,
    outlineVariant = OutlineSubtleLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandPrimaryDark,
    onPrimary = OnBrandDark,
    primaryContainer = AccentSoftDark,
    onPrimaryContainer = OnAccentSoftDark,
    secondary = BrandPrimaryDark,
    onSecondary = OnBrandDark,
    secondaryContainer = SurfaceElevatedDark,
    onSecondaryContainer = TextPrimaryDark,
    error = SpentRedDark,
    onError = Color(0xFF3A0A0A),
    errorContainer = DangerSoftDark,
    onErrorContainer = DangerTextDark,
    background = CanvasDark,
    onBackground = TextPrimaryDark,
    surface = SurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = SurfaceElevatedDark,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = CanvasDark,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = SurfaceElevatedDark,
    surfaceContainerHighest = SurfaceElevatedDark,
    outline = OutlineStrongDark,
    outlineVariant = OutlineSubtleDark,
)

val ManropeFontFamily = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)

val ReceiptTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

val ReceiptShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun ReceiptAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // dynamicColor = false so the emerald fintech brand stays consistent
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extras = if (darkTheme) DarkExtraColors else LightExtraColors

    CompositionLocalProvider(LocalReceiptColors provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ReceiptTypography,
            shapes = ReceiptShapes,
            content = content,
        )
    }
}

object ReceiptTheme {
    val extraColors: ReceiptExtraColors
        @Composable get() = LocalReceiptColors.current
}
