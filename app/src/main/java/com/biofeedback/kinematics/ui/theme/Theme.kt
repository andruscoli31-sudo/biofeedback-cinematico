package com.biofeedback.kinematics.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Palette sobria "da strumento di misura". Colori di stato: nei parametri = verde, soglia superata = ambra/rosso. */
object Pal {
    val bg = Color(0xFF0D1220)
    val surface = Color(0xFF161D30)
    val surface2 = Color(0xFF202A42)
    val line = Color(0xFF33405E)
    val text = Color(0xFFEDF2FA)
    val muted = Color(0xFFA3B1CC)
    val accent = Color(0xFF4FD1C5)
    // un colore per ogni feedback, uguale in Monitor e Profili
    val quiet = Color(0xFF6CB4FF)
    val accel = Color(0xFFB79CFF)
    val decel = Color(0xFFFFB454)
    val peak = Color(0xFFFF7EB6)
    // barre a gradini: verde = attiva il feedback, giallo = tollerato, rosso = escluso
    val inside = Color(0xFF3DD68C)
    val tolerated = Color(0xFFFFD166)
    val outside = Color(0xFFE5484D)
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
    secondaryContainer = Pal.accent, onSecondaryContainer = Pal.bg, surfaceContainerHighest = Pal.surface2,
    surfaceContainer = Pal.surface2, surfaceContainerHigh = Pal.surface2,
    onSurfaceVariant = Pal.muted, outline = Pal.line, error = Pal.bad
)

@Composable
fun BiofeedbackTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Dark, content = content)
