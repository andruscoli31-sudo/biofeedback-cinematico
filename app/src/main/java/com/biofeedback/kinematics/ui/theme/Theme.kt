package com.biofeedback.kinematics.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Palette sobria "da strumento di misura". Colori di stato: quiete = blu, nei parametri = verde, soglia superata = ambra/rosso. */
object Pal {
    val bg = Color(0xFF0F1419)
    val surface = Color(0xFF171E26)
    val surface2 = Color(0xFF1F2933)
    val line = Color(0xFF2E3B47)
    val text = Color(0xFFE6EDF3)
    val muted = Color(0xFF8FA1B3)
    val accent = Color(0xFF4FD1C5)
    val quiet = Color(0xFF5B9BD5)
    val ok = Color(0xFF4CAF7D)
    val warn = Color(0xFFE0A030)
    val bad = Color(0xFFD9534F)
    val seriesA = Color(0xFF4FD1C5)
    val seriesB = Color(0xFFE0A030)
    val seriesC = Color(0xFFB08AF0)
}

private val Dark = darkColorScheme(
    primary = Pal.accent, onPrimary = Color(0xFF00201E),
    secondary = Pal.quiet, background = Pal.bg, onBackground = Pal.text,
    surface = Pal.surface, onSurface = Pal.text, surfaceVariant = Pal.surface2,
    onSurfaceVariant = Pal.muted, outline = Pal.line, error = Pal.bad
)

@Composable
fun BiofeedbackTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Dark, content = content)
