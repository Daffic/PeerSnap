package de.daffic.peersnap.ui.pairing

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.pairing.NfcAvailability
import de.daffic.peersnap.ui.theme.Cyan
import de.daffic.peersnap.ui.theme.Violet

/** Runder Start-Knopf für die NFC-Kopplung; pulsiert, solange sie läuft. */
@Composable
fun NfcPairingPanel(
    availability: NfcAvailability,
    active: Boolean,
    onToggle: () -> Unit,
    message: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(24.dp).testTag("nfc-panel"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (availability) {
            NfcAvailability.READY -> {
                Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                    if (active) Pulse(Modifier.testTag("nfc-pulse"))
                    StartButton(active, onToggle)
                }
                Text(
                    if (active) "Handys Rücken an Rücken halten …" else "Zum Starten tippen",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
            NfcAvailability.UNSUPPORTED -> Hint("Dieses Gerät hat kein NFC. Nutze stattdessen den QR-Code.")
            NfcAvailability.DISABLED -> Hint("NFC ist ausgeschaltet. In den Systemeinstellungen aktivieren.")
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)

@Composable
private fun StartButton(active: Boolean, onToggle: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val breathe = rememberInfiniteTransition(label = "breathe")
    val pulse by breathe.animateFloat(
        1f, 1.07f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breatheScale",
    )
    val press by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "press")
    val scale = press * (if (active) pulse else 1f)
    val description = if (active) "NFC-Kopplung stoppen" else "NFC-Kopplung starten"
    Box(
        Modifier
            .size(112.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Violet, Cyan)))
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = description; stateDescription = if (active) "Läuft" else "Bereit" }
            .testTag("nfc-start"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.Nfc, null, Modifier.size(52.dp), tint = Color.White)
    }
}

/** Drei versetzte Ringe, die sich ausbreiten und verblassen. */
@Composable
private fun Pulse(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "rings")
    Box(modifier.size(220.dp), contentAlignment = Alignment.Center) {
        repeat(3) { i ->
            val progress by transition.animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(2100, easing = LinearOutSlowInEasing), RepeatMode.Restart, StartOffset(i * 700)),
                label = "ring$i",
            )
            Box(
                Modifier
                    .size(112.dp)
                    .graphicsLayer {
                        val s = 1f + progress * 0.95f
                        scaleX = s; scaleY = s
                        alpha = (1f - progress) * 0.6f
                    }
                    .border(BorderStroke(3.dp, Brush.linearGradient(listOf(Violet, Cyan))), CircleShape),
            )
        }
    }
}
