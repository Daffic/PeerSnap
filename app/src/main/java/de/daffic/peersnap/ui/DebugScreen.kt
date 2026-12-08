package de.daffic.peersnap.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.contacts.ContactService
import de.daffic.peersnap.contacts.DuplicateContactException
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.media.MediaSender
import de.daffic.peersnap.media.MediaViewer
import de.daffic.peersnap.media.ViewableMedia
import de.daffic.peersnap.network.NetworkMonitor
import de.daffic.peersnap.network.NetworkStatus
import de.daffic.peersnap.session.SessionState
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uniffi.peersnap_core.CoreException

/**
 * Entwickler-Screen für Paket 4: eigener Key, Kontakte per Key + Alias, einfacher Text-Chat.
 * Wird durch die echte UI (Paket 8) und die NFC-Kopplung (Paket 3) ersetzt.
 */
@Composable
fun DebugScreen(state: SessionState.Unlocked, modifier: Modifier = Modifier) {
    val db = state.db
    val contactService = remember(state) { ContactService(db, state.node) }
    val messenger = state.messenger
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val contacts by db.contactDao().observeAll().collectAsState(emptyList())
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val selected = contacts.firstOrNull { it.id == selectedId }

    val monitor = remember { NetworkMonitor(context) }
    DisposableEffect(monitor) {
        monitor.start()
        onDispose { monitor.stop() }
    }
    val network by monitor.status.collectAsState()

    val mediaSender = remember(state) { MediaSender(context, messenger, File(context.cacheDir, "media-tmp")) }
    var capturing by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // Komprimieren dauert (v. a. Video): währenddessen Knöpfe sperren, danach sofort einen Sendeversuch starten.
    fun enqueue(contactId: Long, work: suspend () -> Unit) {
        busy = true
        scope.launch {
            error = runCatching { work(); messenger.flush(onlyContact = contactId) }.exceptionOrNull()?.let(::describe)
            busy = false
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = selectedId
        if (uri != null && id != null) enqueue(id) { mediaSender.enqueuePicked(id, uri) }
    }

    val viewer = remember(state) { MediaViewer(db) }
    var viewing by remember { mutableStateOf<ViewableMedia?>(null) }
    viewing?.let { v ->
        MediaViewerScreen(v, state.mediaStore ?: return@let, System::currentTimeMillis, onClose = { scope.launch { viewer.close(v.message.id) }; viewing = null }, modifier = modifier)
        return
    }

    if (capturing && selected != null) {
        CaptureScreen(
            outputDir = File(context.cacheDir, "media-tmp"),
            onCaptured = { c ->
                capturing = false
                enqueue(selected.id) {
                    if (c.isVideo) mediaSender.enqueueVideo(selected.id, c.uri, MediaSource.CAMERA, deleteInput = true)
                    else mediaSender.enqueueImage(selected.id, c.uri, MediaSource.CAMERA, deleteInput = true)
                }
            },
            onClose = { capturing = false },
            modifier = modifier,
        )
        return
    }

    // Den Postausgang treibt der MessagingService (Foreground-Service).

    // imePadding: Die Tastatur darf Eingabefeld und Senden-Knopf nicht verdecken.
    Column(modifier.fillMaxSize().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (network) {
            NetworkStatus.BLOCKED -> NetworkBanner(
                "Netzzugriff für die App gesperrt. Einstellungen → Apps → PeerSnap → Netzwerkzugriff erlauben."
            )
            NetworkStatus.OFFLINE -> NetworkBanner("Kein Netzwerk. Nachrichten werden später gesendet.")
            NetworkStatus.ONLINE -> Unit
        }
        val ownKey = state.node.publicKey()
        Text("Mein Key", style = MaterialTheme.typography.labelMedium)
        Text(ownKey, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { copy(context, ownKey) }) { Text("Key kopieren") }
        HorizontalDivider()
        SettingsSection()
        HorizontalDivider()
        PairingSection(ownKey, contacts) { key, alias ->
            runCatching { contactService.add(key, alias, verified = true) }.exceptionOrNull()?.let(::describe)
        }
        HorizontalDivider()

        AddContact(onAdd = { key, alias ->
            scope.launch { error = runCatching { contactService.add(key, alias) }.exceptionOrNull()?.let(::describe) }
        })
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        HorizontalDivider()

        Text("Kontakte", style = MaterialTheme.typography.labelMedium)
        LazyColumn(Modifier.weight(0.35f)) {
            items(contacts, key = { it.id }) { c ->
                Text(
                    text = (if (c.id == selectedId) "▶ " else "") + c.alias + "  (" + c.publicKey.take(8) + "…)",
                    modifier = Modifier.fillMaxWidth().clickable { selectedId = c.id }.padding(vertical = 6.dp),
                )
            }
        }
        HorizontalDivider()

        if (selected == null) {
            Text("Kontakt antippen, um zu chatten.", Modifier.weight(0.65f))
        } else {
            Chat(
                contact = selected,
                db = state.db,
                modifier = Modifier.weight(0.65f),
                onSend = { text -> scope.launch { error = runCatching { messenger.sendText(selected.id, text) }.exceptionOrNull()?.let(::describe) } },
                onDelete = { scope.launch { contactService.remove(selected.id); selectedId = null } },
                onViewed = { messenger.markChatOpened(selected.id) },
                busy = busy,
                onView = { id ->
                    scope.launch {
                        val opened = viewer.open(id)
                        if (opened == null) error = "Nicht mehr ansehbar." else {
                            viewing = opened
                            messenger.flush(onlyContact = selected.id) // sendet die Öffnungsbestätigung
                        }
                    }
                },
                onCamera = { capturing = true },
                onPick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
            )
        }
    }
}

@Composable
private fun AddContact(onAdd: (key: String, alias: String) -> Unit) {
    var key by rememberSaveable { mutableStateOf("") }
    var alias by rememberSaveable { mutableStateOf("") }
    Text("Kontakt hinzufügen", style = MaterialTheme.typography.labelMedium)
    OutlinedTextField(key, { key = it }, label = { Text("Public Key des Kontakts") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(alias, { alias = it }, label = { Text("Alias") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(onClick = { onAdd(key, alias); key = ""; alias = "" }) { Text("Hinzufügen") }
    }
}

@Composable
private fun Chat(
    contact: Contact,
    db: de.daffic.peersnap.data.AppDatabase,
    onSend: (String) -> Unit,
    onDelete: () -> Unit,
    onViewed: suspend () -> Unit,
    busy: Boolean,
    onView: (Long) -> Unit,
    onCamera: () -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val messages by db.messageDao().observeChat(contact.id).collectAsState(emptyList())
    // Text gilt als geöffnet, sobald der Verlauf sichtbar ist (auch für neu eintreffende Nachrichten).
    val unopened = messages.count { it.direction == Direction.INCOMING && it.type == MessageType.TEXT && it.openedAt == null }
    LaunchedEffect(contact.id, unopened) { if (unopened > 0) onViewed() }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(5_000) } }
    var input by rememberSaveable(contact.id) { mutableStateOf("") }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Chat mit ${contact.alias}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onDelete) { Text("Kontakt löschen") }
        }
        LazyColumn(Modifier.weight(1f)) {
            // Abgelaufene Nachrichten sofort ausblenden; der Worker räumt sie später auf.
            items(messages.filterNot { MessagePolicy.isExpired(it, now) }, key = { it.id }) { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(line(m, contact.alias), Modifier.weight(1f))
                    if (m.type != MessageType.TEXT && MessagePolicy.canView(m, now)) {
                        TextButton(onClick = { onView(m.id) }) { Text(if (m.viewCount == 0) "Ansehen" else "Replay") }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCamera, enabled = !busy) { Text("Kamera") }
            TextButton(onClick = onPick, enabled = !busy) { Text("Galerie") }
            if (busy) Text("Wird verarbeitet…", style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, label = { Text("Nachricht") }, modifier = Modifier.weight(1f))
            Button(onClick = { onSend(input); input = "" }, enabled = input.isNotBlank()) { Text("Senden") }
        }
    }
}

private fun line(m: Message, alias: String): String {
    // Medien haben nur einen Pfad als Inhalt: stattdessen Art und Herkunft anzeigen.
    val body = when (m.type) {
        MessageType.TEXT -> m.content
        MessageType.IMAGE -> "[Bild${if (m.source == MediaSource.GALLERY) ", aus Galerie" else ""}]"
        MessageType.VIDEO -> "[Video${if (m.source == MediaSource.GALLERY) ", aus Galerie" else ""}]"
    }
    return if (m.direction == Direction.OUTGOING) {
        val state = when {
            m.openedAt != null -> "gelesen"
            m.status == MessageStatus.DELIVERED -> "zugestellt"
            else -> "wartet (${m.retryCount} Versuche)"
        }
        "Ich: $body  [$state]"
    } else {
        "$alias: $body"
    }
}

private fun describe(e: Throwable): String = when (e) {
    is DuplicateContactException -> "Dieser Kontakt existiert bereits."
    is CoreException.InvalidPublicKey -> "Ungültiger Public Key."
    is IllegalArgumentException -> e.message ?: "Ungültige Eingabe."
    else -> "Fehler: ${e.message ?: e::class.simpleName}"
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("PeerSnap-Key", text))
}

@Composable
private fun NetworkBanner(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(12.dp),
    )
}
