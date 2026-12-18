package app.mhstoday.phone.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.mhstoday.common.Options

// The site's Simple mode colors (style.css: sm-theme-*, sm-accent-*).
fun background(theme: String): Color = when (theme) {
    "dark" -> Color(0xFF0B1636)
    "light" -> Color(0xFFF4F6FB)
    else -> Color.Black
}

fun foreground(theme: String): Color = if (theme == "light") Color(0xFF0B1636) else Color.White

fun accentColor(accent: String, theme: String): Color {
    val light = theme == "light"
    return when (accent) {
        "blue" -> if (light) Color(0xFF1D4FC4) else Color(0xFF7CB7FF)
        "green" -> if (light) Color(0xFF0F7A45) else Color(0xFF6EE7A0)
        "pink" -> if (light) Color(0xFFB8175A) else Color(0xFFFF8FC7)
        "plain" -> foreground(theme)
        else -> if (light) Color(0xFF8A5D00) else Color(0xFFFFD84D)
    }
}

@Composable
fun MhsTheme(o: Options, content: @Composable () -> Unit) {
    val bg = background(o.theme); val fg = foreground(o.theme); val accent = accentColor(o.accent, o.theme)
    val panel = when (o.theme) { "dark" -> Color(0xFF15255A); "light" -> Color.White; else -> Color(0xFF1B1B1B) }
    val scheme = if (o.theme == "light") {
        lightColorScheme(primary = accent, onPrimary = Color.White, background = bg, onBackground = fg, surface = bg, onSurface = fg,
            surfaceVariant = panel, onSurfaceVariant = fg, surfaceContainerHighest = panel, secondaryContainer = accent.copy(alpha = 0.18f))
    } else {
        darkColorScheme(primary = accent, onPrimary = Color.Black, background = bg, onBackground = fg, surface = bg, onSurface = fg,
            surfaceVariant = panel, onSurfaceVariant = fg, surfaceContainerHighest = panel, secondaryContainer = accent.copy(alpha = 0.22f))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
