package de.daffic.peersnap.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    secondary = Cyan,
    tertiary = Pink,
    background = InkDark,
    onBackground = Color(0xFFF1F0FA),
    surface = Color(0xFF191B2A),
    onSurface = Color(0xFFF1F0FA),
    surfaceVariant = Color(0xFF262944),
    onSurfaceVariant = Color(0xFFB9B8CC),
    error = Color(0xFFFF8A9B),
)

private val LightColorScheme = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    secondary = Color(0xFF0090B0),
    tertiary = Color(0xFFD03A8C),
    background = InkLight,
    onBackground = Color(0xFF14142B),
    surface = Color.White,
    onSurface = Color(0xFF14142B),
    surfaceVariant = Color(0xFFE3E2F2),
    onSurfaceVariant = Color(0xFF55546B),
)

/** Eigenes Farbschema statt Dynamic Color, damit das Glas-Design auf allen Geräten gleich aussieht. */
@Composable
fun PeerSnapTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val scheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(colorScheme = scheme, typography = Typography) {
        // Ohne Surface/Scaffold wäre die Standard-Textfarbe schwarz (im Dunkelmodus unlesbar).
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
    }
}
