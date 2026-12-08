package de.daffic.peersnap.ui.settings

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import de.daffic.peersnap.ui.glass.ContentMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.chats.OutboxItem
import de.daffic.peersnap.ui.SettingsSection
import de.daffic.peersnap.ui.glass.glass

/** Einstellungs-Tab: eigener Key, Benachrichtigungen, Akku/Autostart. */
@Composable
fun SettingsScreen(ownKey: String, onCopyKey: () -> Unit, modifier: Modifier = Modifier, outbox: List<OutboxItem> = emptyList(), lockTimeout: Long = 0L, onLockTimeout: (Long) -> Unit = {}) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
        Modifier.widthIn(max = ContentMaxWidth).fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Einstellungen", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
        GlassCard {
            Text("Mein Key", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(ownKey, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onCopyKey, modifier = Modifier.testTag("copy-key")) { Text("Key kopieren") }
        }
        GlassCard { AppLockCard(lockTimeout, onLockTimeout) }
        GlassCard { OutboxCard(outbox) }
        GlassCard {
            Text("Benachrichtigungen & Betrieb", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingsSection()
        }
    }
    }
}

@Composable
internal fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}
