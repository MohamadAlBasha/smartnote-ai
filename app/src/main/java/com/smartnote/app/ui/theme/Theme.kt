package com.smartnote.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

// Notebook palette: paper, fountain-pen ink, ruled lines, red margin, and one highlighter.
val Ink = Color(0xFF1C2B5A)
val Paper = Color(0xFFF7F8FB)
val Rule = Color(0xFFD5DEEC)
val Margin = Color(0xFFC8423B)
val Highlighter = Color(0xFFFFE45C)
val OnHighlighter = Color(0xFF1C2B5A)
val Correct = Color(0xFF2B7A4B)

private val Light = lightColorScheme(
    primary = Ink,
    onPrimary = Paper,
    primaryContainer = Color(0xFFDDE4F5),
    onPrimaryContainer = Ink,
    secondary = Color(0xFF4A5677),
    onSecondary = Color.White,
    secondaryContainer = Highlighter,
    onSecondaryContainer = OnHighlighter,
    background = Paper,
    onBackground = Color(0xFF3D4250),
    surface = Paper,
    onSurface = Color(0xFF2E3443),
    surfaceVariant = Color(0xFFEEF1F7),
    onSurfaceVariant = Color(0xFF646B7B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0F2F7),
    surfaceContainerHighest = Color(0xFFE9ECF3),
    outline = Color(0xFFB7C2D6),
    outlineVariant = Rule,
    error = Margin,
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFDCE4F5),
    onPrimary = Color(0xFF121722),
    primaryContainer = Color(0xFF2C3A66),
    onPrimaryContainer = Color(0xFFDCE4F5),
    secondary = Color(0xFFB8C1D3),
    secondaryContainer = Highlighter,
    onSecondaryContainer = OnHighlighter,
    background = Color(0xFF121722),
    onBackground = Color(0xFFB8C1D3),
    surface = Color(0xFF121722),
    onSurface = Color(0xFFDCE4F5),
    surfaceVariant = Color(0xFF1F2737),
    onSurfaceVariant = Color(0xFF8E98AB),
    surfaceContainerLowest = Color(0xFF161C29),
    surfaceContainerLow = Color(0xFF1A2130),
    surfaceContainer = Color(0xFF1A2130),
    surfaceContainerHigh = Color(0xFF212A3B),
    surfaceContainerHighest = Color(0xFF283245),
    outline = Color(0xFF3A465C),
    outlineVariant = Color(0xFF2C3648),
    error = Color(0xFFE46A62),
    onError = Color(0xFF121722),
)

// Arabic notes should flow right-to-left: let each text decide its direction from its content.
private fun TextStyle.auto() = copy(textDirection = TextDirection.Content)

private val base = Typography()
private val AppTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp).auto(),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp).auto(),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp).auto(),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold).auto(),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold).auto(),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Bold).auto(),
    bodyLarge = base.bodyLarge.copy(lineHeight = 26.sp).auto(),
    bodyMedium = base.bodyMedium.copy(lineHeight = 22.sp).auto(),
    bodySmall = base.bodySmall.auto(),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold).auto(),
    labelMedium = base.labelMedium.auto(),
    labelSmall = base.labelSmall.auto(),
)

@Composable
fun SmartNoteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = AppTypography,
        content = content,
    )
}
