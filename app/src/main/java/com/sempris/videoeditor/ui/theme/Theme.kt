package com.sempris.videoeditor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** One fixed color per action, so a child learns "red is the bin" without reading. */
object ActionColors {
    val Add = Color(0xFF2E9E4F)
    val Split = Color(0xFF1E7BE0)
    val Cut = Color(0xFFE0413A)
    val Sound = Color(0xFFF28C28)
    val Fast = Color(0xFFC2185B)
    val Filter = Color(0xFF0E9F9A)
    /** Tint that hints at the warm filter on the timeline and in the "Warm" pop. */
    val WarmTint = Color(0xFFFF9800)
    /** The marked part (between the two handles) that Cut and Fast act on. */
    val Mark = Color(0xFFFFC107)
    val Save = Color(0xFF2E9E4F)
    val Undo = Color(0xFF7A5AF8)
    val Watch = Color(0xFF1E7BE0)
    val Share = Color(0xFFF28C28)
    val Neutral = Color(0xFF5F6368)
}

val Cream = Color(0xFFFFF8EC)
val Ink = Color(0xFF1F1B16)

private val colors = lightColorScheme(
    primary = ActionColors.Split,
    onPrimary = Color.White,
    secondary = ActionColors.Sound,
    background = Cream,
    onBackground = Ink,
    surface = Cream,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF1E6D3),
    error = ActionColors.Cut,
)

private val typography = Typography(
    headlineLarge = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Black),
    headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    labelLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun VideoEditorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
