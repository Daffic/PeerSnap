package de.daffic.peersnap.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.chats.OutboxItem
import de.daffic.peersnap.chats.OutboxTexts

/** Postausgang: Tags `outbox-summary`, `outbox-<id>` je Zeile, `outbox-more` bei gekürzter Liste. Zeigt höchstens [MAX_SHOWN] Zeilen. */
@Composable
fun OutboxCard(items: List<OutboxItem>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Postausgang", style = MaterialTheme.typography.labelLarge, color = muted)
        Text(OutboxTexts.summary(items.size), Modifier.testTag("outbox-summary"), fontWeight = FontWeight.SemiBold)
        items.take(MAX_SHOWN).forEach { item ->
            Column(Modifier.fillMaxWidth().testTag("outbox-${item.id}")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.alias, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(OutboxTexts.title(item), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = muted)
                }
                val progress = item.progressPercent?.let { " · $it %" }.orEmpty()
                Text(
                    OutboxTexts.waiting(item.waitingMillis) + " · " + OutboxTexts.expiry(item.expiresInMillis) + progress,
                    style = MaterialTheme.typography.bodySmall, color = muted,
                )
            }
        }
        if (items.size > MAX_SHOWN) {
            Text("… und ${items.size - MAX_SHOWN} weitere", Modifier.testTag("outbox-more").padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}

const val MAX_SHOWN = 8
