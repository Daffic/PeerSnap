package de.daffic.peersnap.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

private val LocalHaze = compositionLocalOf<HazeState?> { null }

/**
 * Hintergrund mit Verlauf. Alles in [body] liegt "unter dem Glas" und wird von [glass]-Elementen aus [overlay]
 * unscharf durchscheinen. Ab Android 12 echte Unschärfe, darunter eine milchige Fläche.
 */
@Composable
fun GlassHost(
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    body: @Composable BoxScope.() -> Unit,
) {
    val haze = rememberHazeState()
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val gradient = if (dark) {
        Brush.linearGradient(listOf(colors.background, Color(0xFF1B1245), Color(0xFF0D2A3B)))
    } else {
        Brush.linearGradient(listOf(colors.background, Color(0xFFE0DBFF), Color(0xFFD5F0F8)))
    }
    CompositionLocalProvider(LocalHaze provides haze) {
        Box(modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().hazeSource(haze).background(gradient)) { body() }
            overlay()
        }
    }
}

/** Milchglas-Fläche: Unschärfe des Hintergrunds, leichte Tönung, heller Rand. */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp), strength: Float = 0.35f): Modifier {
    val haze = LocalHaze.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tint = (if (dark) Color(0xFF9A8CFF) else Color.White).copy(alpha = strength * if (dark) 0.35f else 1.2f)
    val rim = Brush.linearGradient(
        listOf(Color.White.copy(alpha = if (dark) 0.45f else 0.9f), Color.White.copy(alpha = 0.06f)),
    )
    val base = this.clip(shape)
    val filled = if (haze != null) {
        base.hazeEffect(haze) {
            blurRadius = 28.dp
            tints = listOf(HazeTint(tint))
            noiseFactor = 0.04f
        }
    } else {
        base.background(tint.copy(alpha = 0.5f))
    }
    return filled.border(1.dp, rim, shape)
}

/** Breiter als das lässt sich ein Chat nicht angenehm lesen; auf Tablets und im Querformat wird der Inhalt zentriert. */
val ContentMaxWidth = 640.dp
