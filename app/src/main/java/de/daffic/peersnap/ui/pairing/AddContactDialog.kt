package de.daffic.peersnap.ui.pairing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kontakt hinzufügen") },
        text = {
            Column {
                Text("Key: ${key.take(8)}…${key.takeLast(4)}", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    alias, { alias = it; error = null },
                    label = { Text("Alias") }, singleLine = true,
                    modifier = Modifier.padding(top = 8.dp).testTag("alias-input"),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { scope.launch { val err = onAdd(key, alias); if (err == null) onDismiss() else error = err } },
                modifier = Modifier.testTag("add-confirm"),
            ) { Text("Hinzufügen") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("add-cancel")) { Text("Abbrechen") } },
    )
}
