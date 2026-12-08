package de.daffic.peersnap.ui.pairing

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Alias vergeben und Kontakt hinzufügen. [onAdd] liefert einen Fehlertext oder `null` bei Erfolg. */
@Composable
fun AddContactDialog(key: String, onAdd: suspend (key: String, alias: String) -> String?, onDismiss: () -> Unit) {
    var alias by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AppDialog(
        title = "Kontakt hinzufügen",
        onDismiss = onDismiss,
        confirmLabel = "Hinzufügen",
        onConfirm = { scope.launch { val err = onAdd(key, alias); if (err == null) onDismiss() else error = err } },
        confirmTag = "add-confirm",
        dismissTag = "add-cancel",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Key: ${key.take(8)}…${key.takeLast(4)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                alias, { alias = it; error = null },
                label = { Text("Alias") }, singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().testTag("alias-input"),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
