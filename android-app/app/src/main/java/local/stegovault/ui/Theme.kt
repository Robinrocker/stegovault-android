package local.stegovault.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Obsidian = Color(0xFF090A0F)
val Panel = Color(0xFF12141C)
val PanelHigh = Color(0xFF1A1D28)
val Stroke = Color(0xFF272B3A)
val Emerald = Color(0xFF10B981)
val Amethyst = Color(0xFF8B5CF6)
val Amber = Color(0xFFF59E0B)
val TextMain = Color(0xFFE6E8EF)
val TextDim = Color(0xFF8B91A5)

private val Scheme = darkColorScheme(
    primary = Emerald,
    onPrimary = Obsidian,
    secondary = Amethyst,
    onSecondary = TextMain,
    secondaryContainer = PanelHigh,
    onSecondaryContainer = Emerald,
    tertiary = Amber,
    background = Obsidian,
    onBackground = TextMain,
    surface = Obsidian,
    onSurface = TextMain,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = TextDim,
    surfaceContainer = Panel,
    outline = Stroke,
    error = Amber,
)

@Composable
fun StegoVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
