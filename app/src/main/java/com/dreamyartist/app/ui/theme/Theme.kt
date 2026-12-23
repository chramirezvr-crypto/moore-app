package com.dreamyartist.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.dreamyartist.app.core.ThemeDto

private fun hex(value: String) = Color(android.graphics.Color.parseColor(value))

private val DreamyLightColors = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF2E1065),
    surface = Color(0xFFFAF9FC),
    surfaceVariant = Color(0xFFE9E4F2),
    onSurface = Color(0xFF181520),
    onSurfaceVariant = Color(0xFF575066),
)

private val DreamyDarkColors = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF1E103F),
    secondaryContainer = Color(0xFF332654),
    onSecondaryContainer = Color(0xFFEDE9FE),
    surface = Color(0xFF110F17),
    surfaceVariant = Color(0xFF242030),
    onSurface = Color(0xFFF3EFFA),
    onSurfaceVariant = Color(0xFFB8B0C8),
)

@Composable
fun DreamyArtistTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    custom: ThemeDto? = null,
    content: @Composable () -> Unit,
) {
    val base = if (darkTheme) DreamyDarkColors else DreamyLightColors
    val colorScheme = custom?.let { t ->
        runCatching {
            val bg = hex(t.background)
            val dark = bg.luminance() < 0.4f
            val text = if (dark) Color.White else Color(0xFF181520)
            val primary = hex(t.primary)
            (if (dark) DreamyDarkColors else DreamyLightColors).copy(
                primary = primary,
                onPrimary = if (primary.luminance() > 0.4f) Color.Black else Color.White,
                tertiary = hex(t.accent),
                background = bg, onBackground = text,
                surface = bg, onSurface = text,
                surfaceVariant = t.surface?.let { runCatching { hex(it) }.getOrNull() }
                    ?: primary.copy(alpha = .14f).compositeOver(bg),
                onSurfaceVariant = text.copy(alpha = .65f),
            )
        }.getOrNull()
    } ?: base

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
