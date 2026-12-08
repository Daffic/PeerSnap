package de.daffic.peersnap.ui.viewer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.ui.formatRemaining
import de.daffic.peersnap.ui.theme.Cyan
import de.daffic.peersnap.ui.theme.Violet

/** Anzeigetexte und Rechnungen der Medienansicht. */
object ViewerTexts {
    /** "Noch 59 min 3 s · 1 Replay übrig" bzw. "… · letzte Ansicht". */
    fun info(secondsLeft: Long, viewsLeft: Int): String =
        "Noch ${formatRemaining(secondsLeft.coerceAtLeast(0))} · " + if (viewsLeft > 0) "1 Replay übrig" else "letzte Ansicht"

    /** Spielzeit als "0:07", "1:05", "12:03", "1:02:03". Negative Werte zählen als 0. */
    fun clock(millis: Long): String {
        val total = (millis.coerceAtLeast(0)) / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** Anteil 0..1; bei unbekannter Dauer 0. */
    fun fraction(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

private val Scrim = Color.Black.copy(alpha = 0.5f)
private val Rim = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))

/** Kopfzeile: runder Schließen-Knopf links, Infoblase mittig zentriert. */
@Composable
fun ViewerChrome(info: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .size(44.dp)
                .background(Scrim, CircleShape)
                .border(Rim, CircleShape)
                .clickable(role = Role.Button, onClick = onClose)
                .testTag("viewer-close")
                .semantics { contentDescription = "Schließen" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Close, null, tint = Color.White) }
        Text(
            info,
            Modifier
                .align(Alignment.Center)
                .testTag("viewer-info")
                .background(Scrim, RoundedCornerShape(50))
                .border(Rim, RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Eigene Steuerung für Videos: Play/Pause, Fortschritt, Zeiten. */
@Composable
fun VideoControls(
    playing: Boolean,
    ended: Boolean,
    positionMs: Long,
    durationMs: Long,
    onToggle: () -> Unit,
    onSeek: (fraction: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: ViewerTexts.fraction(positionMs, durationMs)
    val label = when {
        ended -> "Nochmal abspielen"
        playing -> "Pause"
        else -> "Wiedergabe"
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .background(Scrim, RoundedCornerShape(32.dp))
            .border(Rim, RoundedCornerShape(32.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(Brush(Violet, Cyan), CircleShape)
                .clickable(role = Role.Button, onClick = onToggle)
                .testTag("play-toggle")
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Icon(if (ended) Icons.Default.Replay else if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White) }
        Text(ViewerTexts.clock(positionMs), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp))
        Slider(
            value = fraction,
            onValueChange = { dragging = it; onSeek(it) },
            onValueChangeFinished = { dragging = null },
            modifier = Modifier.weight(1f).testTag("seek-bar"),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Cyan, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
        )
        Text(ViewerTexts.clock(durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp))
    }
}

private fun Brush(a: Color, b: Color) = androidx.compose.ui.graphics.Brush.linearGradient(listOf(a, b))
