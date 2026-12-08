package de.daffic.peersnap.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.chats.TtlOptions
import de.daffic.peersnap.ui.pairing.AppDialog

/** Auswahl der Lebensdauer. Tags: `ttl-<millis>` je Option, `ttl-default` für "Standard". [onPick] liefert null für den Standard. */
@Composable
fun TtlDialog(current: Long?, default: Long, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        title = "Timer",
        onDismiss = onDismiss,
        confirmLabel = null,
        onConfirm = {},
        confirmTag = "ttl-unused",
        dismissTag = "ttl-cancel",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Nachrichten verschwinden nach dieser Zeit, nachdem sie geöffnet wurden.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            TtlOptions.all.forEach { ttl -> Option("ttl-$ttl", TtlOptions.label(ttl), current == ttl) { onPick(ttl); onDismiss() } }
            Option("ttl-default", "Standard (${TtlOptions.label(default)})", current == null) { onPick(null); onDismiss() }
        }
    }
}

@Composable
private fun Option(tag: String, label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().testTag(tag).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, modifier = Modifier.padding(end = 12.dp, top = 10.dp, bottom = 10.dp))
        Text(label)
    }
}
