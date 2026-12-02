package br.dev.nibus.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import br.dev.nibus.R

val Ink = Color(0xFF050807)
val InkSoft = Color(0xFF08100D)
val SurfaceDark = Color(0xFF0D1513)
val SurfaceLight = Color(0xFF14201C)
val Lime = Color(0xFFB8FF3C)
val LimeDeep = Color(0xFF7DBE1D)
val Mint = Color(0xFF55E6A1)
val Amber = Color(0xFFFFC857)
val TextMain = Color(0xFFEAF4EE)
val TextMuted = Color(0xFF8FA79B)
val Danger = Color(0xFFFF6B6B)
val Divider = Color(0x14FFFFFF)

val Bebas = FontFamily(Font(R.font.bebas_neue))

val AppTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Bebas,
        fontWeight = FontWeight.Normal,
        fontSize = 108.sp,
        lineHeight = 108.sp,
        letterSpacing = 2.sp
    ),
    displayMedium = TextStyle(
        fontFamily = Bebas,
        fontWeight = FontWeight.Normal,
        fontSize = 64.sp,
        lineHeight = 64.sp,
        letterSpacing = 1.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = Bebas,
        fontWeight = FontWeight.Normal,
        fontSize = 38.sp,
        lineHeight = 42.sp,
        letterSpacing = 1.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = Bebas,
        fontWeight = FontWeight.Normal,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = 1.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp,
        letterSpacing = 1.1.sp
    )
)

private val Colors = darkColorScheme(
    primary = Lime,
    onPrimary = Ink,
    primaryContainer = LimeDeep,
    onPrimaryContainer = Ink,
    secondary = Mint,
    onSecondary = Ink,
    tertiary = Amber,
    background = Ink,
    onBackground = TextMain,
    surface = SurfaceDark,
    onSurface = TextMain,
    surfaceVariant = SurfaceLight,
    onSurfaceVariant = TextMuted,
    outline = Color(0xFF2A3A33),
    error = Danger,
    onError = Ink
)

@Composable
fun NibusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Colors,
        typography = AppTypography,
        content = content
    )
}
