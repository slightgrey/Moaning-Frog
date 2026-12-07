package com.moaningfrog.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val PondDeep = Color(0xFF0B3D4A)
val PondMid = Color(0xFF1B6E7A)
val PondLight = Color(0xFF8FE3D3)
val Lily = Color(0xFFB8E986)
val Coral = Color(0xFFE85D75)
val Sun = Color(0xFFFFD166)

// Companion shades for the raised "3D" buttons: the face, and the darker base it sits on.
val LilyDeep = Color(0xFF5E9A3A)
val SoftFace = Color(0xFF26808E)
val SoftBase = Color(0xFF0E4652)

private val Colors = darkColorScheme(
    primary = Lily,
    onPrimary = Color(0xFF13321A),
    secondary = Sun,
    onSecondary = Color(0xFF3A2C00),
    tertiary = Coral,
    background = PondDeep,
    onBackground = Color.White,
    surface = Color(0xFF12505E),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1A6170),
    onSurfaceVariant = Color(0xFFD5EFEA),
    error = Coral,
)

private val Type = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Black, fontSize = 52.sp, letterSpacing = (-1).sp),
    displayMedium = TextStyle(fontWeight = FontWeight.Black, fontSize = 40.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
    bodyLarge = TextStyle(fontSize = 17.sp),
    bodyMedium = TextStyle(fontSize = 15.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp),
)

@Composable
fun MoaningFrogTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)
}
