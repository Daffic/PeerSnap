package de.daffic.peersnap.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.applock.LockTimeouts
import de.daffic.peersnap.ui.ChoiceRow

/** Auswahl, wie lange die App im Hintergrund entsperrt bleibt. Tags: `lock-<millis>` je Option, `lock-hint`. */
@Composable
fun AppLockCard(current: Long, onPick: (Long) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("App-Sperre", style = MaterialTheme.typography.labelLarge, color = muted)
        Text(
            "Nach dieser Zeit im Hintergrund musst du dich wieder ausweisen. Nachrichten werden auch bei gesperrter App weiter empfangen.",
            Modifier.testTag("lock-hint").padding(bottom = 6.dp),
            style = MaterialTheme.typography.bodySmall, color = muted,
        )
        LockTimeouts.options.forEach { ms -> ChoiceRow("lock-$ms", LockTimeouts.label(ms), current == ms) { onPick(ms) } }
    }
}
