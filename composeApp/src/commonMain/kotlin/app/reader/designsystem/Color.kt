package app.reader.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private val InkPrimary = Color(0xFF1E1E22)
private val InkOnPrimary = Color(0xFFF7F5EE)
private val Vermilion = Color(0xFFC0392B)
private val VermilionContainer = Color(0xFFF6D6CF)
private val Sumi = Color(0xFF14141A)
private val Paper = Color(0xFFF7F5EE)
private val PaperVariant = Color(0xFFEBE7DC)
private val Outline = Color(0xFFBFB9AC)

internal val LightReaderColors: ColorScheme = lightColorScheme(
    primary = InkPrimary,
    onPrimary = InkOnPrimary,
    primaryContainer = Color(0xFF2C2C33),
    onPrimaryContainer = Paper,
    secondary = Vermilion,
    onSecondary = Color.White,
    secondaryContainer = VermilionContainer,
    onSecondaryContainer = Color(0xFF40140F),
    tertiary = Color(0xFF7C7259),
    onTertiary = Color.White,
    background = Paper,
    onBackground = Sumi,
    surface = Paper,
    onSurface = Sumi,
    surfaceVariant = PaperVariant,
    onSurfaceVariant = Color(0xFF44423B),
    outline = Outline,
    outlineVariant = Color(0xFFD9D3C4),
)

internal val DarkReaderColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFE7E2D4),
    onPrimary = Sumi,
    primaryContainer = Color(0xFF2C2C33),
    onPrimaryContainer = Paper,
    secondary = Color(0xFFE9897F),
    onSecondary = Color(0xFF3F0E07),
    secondaryContainer = Color(0xFF5A1B12),
    onSecondaryContainer = VermilionContainer,
    tertiary = Color(0xFFCBC09F),
    onTertiary = Color(0xFF332D1A),
    background = Sumi,
    onBackground = Paper,
    surface = Color(0xFF1B1B22),
    onSurface = Paper,
    surfaceVariant = Color(0xFF2A2A33),
    onSurfaceVariant = Color(0xFFC9C5B7),
    outline = Color(0xFF5A5A66),
    outlineVariant = Color(0xFF383841),
)
