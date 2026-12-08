package de.daffic.peersnap.ui.gate

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.session.SessionState
import de.daffic.peersnap.ui.glass.GlassHost
import de.daffic.peersnap.ui.glass.glass
import de.daffic.peersnap.ui.pairing.AppDialog
import de.daffic.peersnap.ui.theme.Cyan
import de.daffic.peersnap.ui.theme.Pink
import de.daffic.peersnap.ui.theme.Violet

/**
 * Bildschirm vor dem Entsperren bzw. bei nicht lesbaren Daten.
 * Tags: gate-message, gate-unlock, gate-reset, reset-confirm, reset-cancel.
 */
@Composable
fun GateScreen(state: SessionState, onUnlock: () -> Unit, onReset: () -> Unit, modifier: Modifier = Modifier) {
    GlassHost(modifier, body = {}, overlay = {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("PeerSnap", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Column(Modifier.glass(RoundedCornerShape(26.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(message(state), Modifier.testTag("gate-message"), textAlign = TextAlign.Center)
                when (state) {
                    SessionState.AuthRequired -> GateButton("Entsperren", "gate-unlock", listOf(Violet, Cyan), onUnlock)
                    SessionState.KeyInvalidated, SessionState.Corrupted -> ResetButton(onReset)
                    else -> Unit
                }
            }
        }
    })
}

private fun message(state: SessionState): String = when (state) {
    SessionState.Locked -> "Wird entsperrt …"
    SessionState.AuthRequired -> "PeerSnap ist gesperrt."
    SessionState.DeviceNotSecure -> "Bitte richte zuerst eine Displaysperre (PIN, Muster oder Passwort) ein."
    SessionState.KeyInvalidated, SessionState.Corrupted -> "Die lokalen Daten sind nicht mehr lesbar (z. B. weil die Displaysperre entfernt wurde)."
    is SessionState.StartFailed -> "Start fehlgeschlagen: ${state.reason}"
    is SessionState.Unlocked -> "Entsperrt."
}

@Composable
private fun ResetButton(onReset: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    GateButton("Zurücksetzen", "gate-reset", listOf(Color(0xFFFF5C7A), Pink)) { confirm = true }
    if (confirm) {
        AppDialog(
            title = "Alles löschen?",
            onDismiss = { confirm = false },
            confirmLabel = "Löschen",
            onConfirm = { confirm = false; onReset() },
            confirmTag = "reset-confirm",
            dismissTag = "reset-cancel",
            destructive = true,
        ) {
            Text("Kontakte, Nachrichten und Medien gehen unwiederbringlich verloren.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GateButton(label: String, tag: String, colors: List<Color>, onClick: () -> Unit) {
    Text(
        label,
        Modifier.testTag(tag).clip(RoundedCornerShape(50)).background(Brush.linearGradient(colors))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 28.dp, vertical = 14.dp),
        color = Color.White, fontWeight = FontWeight.SemiBold,
    )
}
