package id.senryuu.midiroom.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Cream = Color(0xFFF3F1E8)
val Ink = Color(0xFF1B1B1B)
val Muted = Color(0xFF6B6656)
val CardWhite = Color(0xFFFFFDF7)
val OutlineSoft = Color(0xFFDDD8C8)
val Accent = Color(0xFFD9552B)
val AccentDeep = Color(0xFFB23E1A)
val AccentSoft = Color(0xFFF7DDD2)
val AccentInk = Color(0xFF4A1A0A)
val Green = Color(0xFF2F7A4F)
val GreenSoft = Color(0xFFDCEFE1)
val TagBg = Color(0xFFEDE9DA)
val InkSoft = Color(0xFF2C2824)

private val MidiColors = lightColorScheme(
    primary = Ink,
    onPrimary = Cream,
    primaryContainer = Color(0xFFE8E4D5),
    onPrimaryContainer = Ink,
    secondary = Accent,
    onSecondary = Color.White,
    secondaryContainer = AccentSoft,
    onSecondaryContainer = Color(0xFF4A1A0A),
    background = Cream,
    onBackground = Ink,
    surface = CardWhite,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEAE6D8),
    onSurfaceVariant = Muted,
    outline = OutlineSoft,
    outlineVariant = Color(0xFFE6E1D2),
    error = Color(0xFFB3261E),
)

private val MidiTypography = Typography().let { base ->
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    )
}

@Composable
fun MidiRoomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MidiColors,
        typography = MidiTypography,
        content = content,
    )
}
