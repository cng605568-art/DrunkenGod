package io.github.cng605568art.dgrloader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object DgrColors {
    val Background = Color(0xFF0A0C12)
    val Surface = Color(0xFF131722)
    val SurfaceHigh = Color(0xFF1B2030)
    val SurfaceHighest = Color(0xFF242B3E)
    val Outline = Color(0xFF2A3145)
    val Primary = Color(0xFFFF3D8B)
    val PrimaryDeep = Color(0xFFB0145A)
    val Secondary = Color(0xFF39D5FF)
    val Success = Color(0xFF3DDC97)
    val Warning = Color(0xFFFFB020)
    val Error = Color(0xFFFF5370)
    val OnSurface = Color(0xFFE8ECF5)
    val Muted = Color(0xFF9AA3B8)
}

private val DgrColorScheme = darkColorScheme(
    primary = DgrColors.Primary,
    onPrimary = Color.White,
    primaryContainer = DgrColors.PrimaryDeep,
    onPrimaryContainer = Color.White,
    secondary = DgrColors.Secondary,
    onSecondary = Color(0xFF00141A),
    tertiary = DgrColors.Success,
    background = DgrColors.Background,
    onBackground = DgrColors.OnSurface,
    surface = DgrColors.Surface,
    onSurface = DgrColors.OnSurface,
    surfaceVariant = DgrColors.SurfaceHigh,
    onSurfaceVariant = DgrColors.Muted,
    surfaceContainer = DgrColors.Surface,
    surfaceContainerHigh = DgrColors.SurfaceHigh,
    surfaceContainerHighest = DgrColors.SurfaceHighest,
    error = DgrColors.Error,
    onError = Color.White,
    outline = DgrColors.Outline,
    outlineVariant = DgrColors.Outline,
)

private val Base = Typography()

private val DgrTypography = Base.copy(
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
)

val MonoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)

@Composable
fun DgrTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DgrColorScheme,
        typography = DgrTypography,
        content = content,
    )
}
