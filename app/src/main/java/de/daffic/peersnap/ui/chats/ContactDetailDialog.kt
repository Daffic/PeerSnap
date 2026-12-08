package de.daffic.peersnap.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.contacts.ContactService
import de.daffic.peersnap.ui.pairing.AppDialog
import kotlinx.coroutines.launch

/**
 * Kontaktdetails: Alias und Notiz bearbeiten, Verifiziert-Status und Key anzeigen.
 * [onSave] liefert einen Fehlertext oder `null` bei Erfolg (Dialog schließt dann).
 * Tags: detail-alias, detail-note, detail-verified, detail-key, detail-save, detail-cancel.
 */
@Composable
fun ContactDetailDialog(
    alias: String,
    note: String,
    publicKey: String,
    verified: Boolean,
    onSave: suspend (alias: String, note: String) -> String?,
    onDismiss: () -> Unit,
) {
    var aliasText by remember { mutableStateOf(alias) }
    var noteText by remember { mutableStateOf(note) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(18.dp)
    AppDialog(
        title = "Kontakt",
        onDismiss = onDismiss,
        confirmLabel = "Speichern",
        onConfirm = { scope.launch { val err = onSave(aliasText, noteText); if (err == null) onDismiss() else error = err } },
        confirmTag = "detail-save",
        dismissTag = "detail-cancel",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                aliasText, { aliasText = it; error = null },
                label = { Text("Alias") }, singleLine = true, shape = shape,
                modifier = Modifier.fillMaxWidth().testTag("detail-alias"),
            )
            OutlinedTextField(
                noteText, { if (it.length <= ContactService.MAX_NOTE_LENGTH) noteText = it; error = null },
                label = { Text("Notiz (nur für dich)") }, minLines = 2, maxLines = 4, shape = shape,
                modifier = Modifier.fillMaxWidth().testTag("detail-note"),
            )
            Text(
                if (verified) "Verifiziert" else "Nicht verifiziert",
                Modifier.testTag("detail-verified"),
                style = MaterialTheme.typography.labelLarge,
                color = if (verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(publicKey, Modifier.testTag("detail-key"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
