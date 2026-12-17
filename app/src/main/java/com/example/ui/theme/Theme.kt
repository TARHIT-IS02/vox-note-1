package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AccentColorOption
import com.example.data.preferences.DarkSurfaceShade

@Immutable
data class VoxPalette(
    val background: Color,
    val surface: Color,
    val card: Color,
    val border: Color,
    val borderSubtle: Color,
    val accent: Color,
    val accentContainer: Color,
    val onAccent: Color,
    val trackOff: Color,
    val textPrimary: Color = TextPrimaryDark,
    val textSecondary: Color = TextSecondaryDark,
    val textMuted: Color = TextMutedDark,
    val danger: Color = DangerMuted,
    val success: Color = SuccessMuted,
    val warning: Color = WarningMuted
)

val LocalVoxPalette = staticCompositionLocalOf {
    VoxPalette(
        background = Color(DarkSurfaceShade.OBSIDIAN.backgroundHex),
        surface = Color(DarkSurfaceShade.OBSIDIAN.surfaceHex),
        card = Color(DarkSurfaceShade.OBSIDIAN.cardHex),
        border = Color(DarkSurfaceShade.OBSIDIAN.borderHex),
        borderSubtle = Color.White.copy(alpha = 0.06f),
        accent = Color(AccentColorOption.SLATE_BLUE.colorHex),
        accentContainer = Color(AccentColorOption.SLATE_BLUE.containerHex),
        onAccent = Color(0xFF0A0B0E),
        trackOff = Color(0xFF2C303A)
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun VoxNoteTheme(
    surfaceShade: DarkSurfaceShade = DarkSurfaceShade.OBSIDIAN,
    accentOption: AccentColorOption = AccentColorOption.SLATE_BLUE,
    content: @Composable () -> Unit
) {
    val bg = Color(surfaceShade.backgroundHex)
    val surface = Color(surfaceShade.surfaceHex)
    val card = Color(surfaceShade.cardHex)
    val border = Color(surfaceShade.borderHex)
    val accent = Color(accentOption.colorHex)
    val accentContainer = Color(accentOption.containerHex)
    val onAccent = Color(0xFF0A0B0E)

    val palette = VoxPalette(
        background = bg,
        surface = surface,
        card = card,
        border = border,
        borderSubtle = Color.White.copy(alpha = 0.06f),
        accent = accent,
        accentContainer = accentContainer,
        onAccent = onAccent,
        trackOff = Color(0xFF2F333D)
    )

    val colorScheme = darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = TextPrimaryDark,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = card,
        onSecondaryContainer = TextPrimaryDark,
        background = bg,
        onBackground = TextPrimaryDark,
        surface = surface,
        onSurface = TextPrimaryDark,
        surfaceVariant = card,
        onSurfaceVariant = TextSecondaryDark,
        outline = border,
        outlineVariant = Color.White.copy(alpha = 0.08f),
        error = DangerMuted,
        onError = onAccent
    )

    CompositionLocalProvider(LocalVoxPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
