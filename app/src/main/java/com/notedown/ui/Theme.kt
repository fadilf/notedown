package com.notedown.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notedown.R

internal val RecordingRed = Color(0xFFD93A3A)
internal val ControlSurface = Color(0xFF2A2D35)
internal val ControlOutline = Color(0xFF3A3E47)
internal val ControlText = Color(0xFFE8E9EC)
internal val ControlMuted = Color(0xFFA9ADB5)
internal val Mono = FontFamily(Font(R.font.jetbrains_mono))

private val ScratchpadColors = lightColorScheme(
    primary = Color(0xFF2F55D4), onPrimary = Color.White,
    primaryContainer = Color(0xFFE8EDFC), onPrimaryContainer = Color(0xFF1F3FA8),
    secondary = Color(0xFF3E434C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3F3F1), onSecondaryContainer = Color(0xFF15171C),
    background = Color(0xFFF3F3F1), onBackground = Color(0xFF15171C),
    surface = Color.White, onSurface = Color(0xFF15171C),
    surfaceVariant = Color(0xFFF3F3F1), onSurfaceVariant = Color(0xFF5F646D),
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFF15171C), inverseOnSurface = Color.White,
    inversePrimary = Color(0xFFAABEFF),
    surfaceBright = Color.White, surfaceDim = Color(0xFFE2E2DE),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF3F3F1),
    surfaceContainerHighest = Color(0xFFE8E8E4),
    outline = Color(0xFF737781), outlineVariant = Color(0xFFE2E2DE),
    error = Color(0xFFB42323), onError = Color.White,
    errorContainer = Color(0xFFFDECEC), onErrorContainer = Color(0xFF6B2A2A)
)

private val Inter = FontFamily(
    Font(R.font.inter, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.inter, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.inter, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.inter, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

private fun inter(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val ScratchpadTypography = Typography(
    headlineSmall = inter(22, 28, FontWeight.Bold).copy(letterSpacing = (-0.44).sp),
    titleLarge = inter(18, 24, FontWeight.Bold),
    titleMedium = inter(15, 21, FontWeight.SemiBold),
    titleSmall = inter(14, 20, FontWeight.SemiBold),
    bodyLarge = inter(16, 25),
    bodyMedium = inter(14, 21),
    bodySmall = inter(12, 18),
    labelLarge = inter(14, 20, FontWeight.SemiBold),
    labelMedium = inter(12, 17, FontWeight.SemiBold),
    labelSmall = inter(11, 15, FontWeight.Medium)
)

@Composable fun NotedownTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ScratchpadColors,
        typography = ScratchpadTypography,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}
