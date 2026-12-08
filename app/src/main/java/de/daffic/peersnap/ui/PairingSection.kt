package de.daffic.peersnap.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.pairing.NfcAvailability
import de.daffic.peersnap.pairing.PairingCoordinator
import de.daffic.peersnap.ui.pairing.AddContactDialog
import de.daffic.peersnap.ui.pairing.NfcPairingPanel

/**
 * NFC-Kopplung: Handys aneinanderhalten, danach Alias vergeben und bestätigen.
 * Kontakte aus der NFC-Kopplung gelten als verifiziert.
 */
@Composable
fun PairingSection(
    ownKey: String,
    contacts: List<Contact>,
    onAdd: suspend (publicKey: String, alias: String) -> String?, // liefert Fehlertext oder null
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val availability = remember { NfcAvailability.of(context) }

    var active by remember { mutableStateOf(false) }
    var peerKey by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val currentContacts by rememberUpdatedState(contacts)
    // Der Coordinator läuft nur, solange der Abschnitt aktiv ist (Reader/Karte nur im Vordergrund).
    val coordinator = remember(active) { if (active && activity != null) PairingCoordinator(activity, ownKey, scope) else null }
    DisposableEffect(coordinator) {
        coordinator?.start()
        onDispose { coordinator?.stop() }
    }
    LaunchedEffect(coordinator) {
        coordinator?.peerKeys?.collect { key ->
            active = false // nach dem ersten Treffer beenden, damit kein zweiter Tap den Dialog überschreibt
            val existing = currentContacts.firstOrNull { it.publicKey == key }
            if (existing != null) message = "Schon als Kontakt gespeichert: ${existing.alias}" else peerKey = key
        }
    }

    NfcPairingPanel(availability, active, onToggle = { message = null; active = !active }, message = message)

    peerKey?.let { key -> AddContactDialog(key, onAdd, onDismiss = { peerKey = null }) }
}
