package uk.swolo.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SwoloLightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFFE95768),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDADF),
    onPrimaryContainer = Color(0xFF5B1020),
    secondary = Color(0xFF123E45),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC7E8E1),
    onSecondaryContainer = Color(0xFF082B31),
    background = Color(0xFFF7F5F0),
    onBackground = Color(0xFF172126),
    surface = Color(0xFFFFFBF7),
    onSurface = Color(0xFF172126),
    surfaceVariant = Color(0xFFE9E5DE),
    onSurfaceVariant = Color(0xFF586467),
    outline = Color(0xFFD7D4CC),
    error = Color(0xFFB73748),
    onError = Color(0xFFFFFFFF)
)

private val SwoloDarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFFF7180),
    onPrimary = Color(0xFF5B1020),
    primaryContainer = Color(0xFF8A293A),
    onPrimaryContainer = Color(0xFFFFDADF),
    secondary = Color(0xFFB9E0D8),
    onSecondary = Color(0xFF082B31),
    secondaryContainer = Color(0xFF204C52),
    onSecondaryContainer = Color(0xFFC7E8E1),
    background = Color(0xFF0E1B1E),
    onBackground = Color(0xFFF4F4EF),
    surface = Color(0xFF17282C),
    onSurface = Color(0xFFF4F4EF),
    surfaceVariant = Color(0xFF20363A),
    onSurfaceVariant = Color(0xFFB7C3C1),
    outline = Color(0xFF385055),
    error = Color(0xFFFF8992),
    onError = Color(0xFF5B1020)
)

private val SwoloTypography = Typography(
    displayLarge = TextStyle(fontSize = 36.sp, lineHeight = 43.sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
)

private val SwoloShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

object SwoloSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val screen = 20.dp
}

@Composable
fun SWOLOTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) SwoloDarkColors else SwoloLightColors,
        typography = SwoloTypography,
        shapes = SwoloShapes,
        content = content
    )
}
