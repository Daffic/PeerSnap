package de.daffic.peersnap.ui.shell

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.DelicateCoroutinesApi
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.PeerSnapApp
import de.daffic.peersnap.chats.ChatBubbles
import de.daffic.peersnap.chats.ChatSummaries
import de.daffic.peersnap.chats.Outbox
import de.daffic.peersnap.contacts.ContactService
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.media.MediaSender
import de.daffic.peersnap.media.MediaViewer
import de.daffic.peersnap.media.ViewableMedia
import de.daffic.peersnap.network.NetworkMonitor
import de.daffic.peersnap.network.NetworkStatus
import de.daffic.peersnap.pairing.NfcAvailability
import de.daffic.peersnap.session.SessionState
import de.daffic.peersnap.ui.CaptureScreen
import de.daffic.peersnap.ui.MediaViewerScreen
import de.daffic.peersnap.ui.PairingSection
import de.daffic.peersnap.ui.chats.ChatListScreen
import de.daffic.peersnap.ui.chats.ChatBody
import de.daffic.peersnap.ui.chats.ChatOverlay
import de.daffic.peersnap.ui.copyToClipboard
import de.daffic.peersnap.ui.describe
import de.daffic.peersnap.ui.glass.DialogHost
import de.daffic.peersnap.ui.glass.DialogHostState
import de.daffic.peersnap.ui.glass.GlassRoutes
import de.daffic.peersnap.ui.glass.GlassSheet
import de.daffic.peersnap.ui.glass.LocalDialogHost
import de.daffic.peersnap.ui.glass.glass
import de.daffic.peersnap.ui.pairing.PairingChoice
import de.daffic.peersnap.ui.pairing.QrPairingPanel
import de.daffic.peersnap.ui.pairing.QrScanner
import de.daffic.peersnap.ui.settings.SettingsScreen
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PairStage { CHOOSE, NFC, QR }

/** Oberste Ebene für den entsperrten Zustand: Tabs (Chats, Einstellungen), Chat, Pairing, Kamera, Medienansicht. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
fun AppShell(state: SessionState.Unlocked, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = state.db
    val messenger = state.messenger
    val scope = rememberCoroutineScope()
    val contactService = remember(state) { ContactService(db, state.node) }
    val mediaSender = remember(state) { MediaSender(context, messenger, File(context.cacheDir, "media-tmp")) }
    val viewer = remember(state) { MediaViewer(db) }

    val contacts by db.contactDao().observeAll().collectAsState(emptyList())
    val messages by db.messageDao().observeAll().collectAsState(emptyList())
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(5_000); now = System.currentTimeMillis() } }

    var tab by rememberSaveable { mutableStateOf(Tab.CHATS) }
    var openChatId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pairing by rememberSaveable { mutableStateOf(false) }
    var stage by rememberSaveable { mutableStateOf(PairStage.CHOOSE) }
    LaunchedEffect(pairing) { if (pairing) stage = PairStage.CHOOSE }
    var capturing by rememberSaveable { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<ViewableMedia?>(null) }
    // Verschwindet die Oberfläche (App-Sperre) während einer Ansicht, muss diese trotzdem sauber enden (ggf. Datei vernichten).
    val latestViewing by rememberUpdatedState(viewing)
    DisposableEffect(viewer) {
        onDispose { latestViewing?.let { v -> @OptIn(DelicateCoroutinesApi::class) GlobalScope.launch(Dispatchers.IO) { viewer.close(v.message.id) } } }
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(error) { if (error != null) { delay(4_000); error = null } }

    val monitor = remember { NetworkMonitor(context) }
    DisposableEffect(monitor) { monitor.start(); onDispose { monitor.stop() } }
    val network by monitor.status.collectAsState()

    val outbox = remember(contacts, messages, now) { Outbox.build(contacts, messages, now) }
    val summaries by remember { derivedStateOf { ChatSummaries.build(contacts, messages, now) } }
    val openContact = contacts.firstOrNull { it.id == openChatId }

    fun enqueue(contactId: Long, work: suspend () -> Unit) {
        busy = true
        scope.launch {
            error = runCatching { work(); messenger.flush(onlyContact = contactId) }.exceptionOrNull()?.let(::describe)
            busy = false
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = openChatId
        if (uri != null && id != null) enqueue(id) { mediaSender.enqueuePicked(id, uri) }
    }

    // Zurück schließt immer die oberste Ebene (Ansicht, Kamera, Pairing, Chat, Einstellungen).
    val nav = NavState(tab, openChatId, pairing, capturing, viewing != null)
    BackHandler(enabled = BackNavigation.onBack(nav) != null) {
        val next = BackNavigation.onBack(nav) ?: return@BackHandler
        if (nav.viewing && !next.viewing) viewing?.let { v -> scope.launch { viewer.close(v.message.id) } }
        viewing = if (next.viewing) viewing else null
        capturing = next.capturing
        pairing = next.pairing
        openChatId = next.openChatId
        tab = next.tab
    }

    // Ungeöffneten Text als geöffnet markieren, solange der Chat sichtbar ist (auch für neu eintreffende).
    val unopenedText = openChatId?.let { id ->
        messages.count { it.contactId == id && it.direction == Direction.INCOMING && it.type == MessageType.TEXT && it.openedAt == null }
    } ?: 0
    LaunchedEffect(openChatId, unopenedText) { openChatId?.let { if (unopenedText > 0) messenger.markChatOpened(it) } }

    val app = context.applicationContext as PeerSnapApp
    var lockTimeout by remember { mutableStateOf(app.settings.lockTimeoutMillis) }
    val dialogs = remember { DialogHostState() }
    CompositionLocalProvider(LocalDialogHost provides dialogs) {
    Box(modifier.fillMaxSize()) {
        // Ein fester Glas-Hintergrund für alle Screens: nur Inhalt und Leisten gleiten ineinander.
        GlassRoutes(
            target = openContact?.id,
            modifier = Modifier.imePadding(),
            body = { chatId ->
                val contact = contacts.firstOrNull { it.id == chatId }
                if (contact == null) {
                    AnimatedContent(tab, transitionSpec = { fadeIn(spring(stiffness = 300f)) + scaleIn(initialScale = 0.96f) togetherWith fadeOut() + scaleOut(targetScale = 0.96f) }, label = "tab") { current ->
                        when (current) {
                            Tab.CHATS -> ChatListScreen(summaries, now, onOpen = { openChatId = it }, onPair = { pairing = true })
                            Tab.SETTINGS -> SettingsScreen(state.node.publicKey(), onCopyKey = { copyToClipboard(context, "PeerSnap-Key", state.node.publicKey()) }, outbox = outbox, lockTimeout = lockTimeout, onLockTimeout = { lockTimeout = it; app.settings.lockTimeoutMillis = it })
                        }
                    }
                } else {
                    val bubbles = remember(messages, now, contact.id) { ChatBubbles.build(messages.filter { it.contactId == contact.id }, now) }
                    ChatBody(bubbles, alias = contact.alias) { id ->
                        scope.launch {
                            val opened = viewer.open(id)
                            if (opened == null) {
                                error = "Nicht mehr ansehbar."
                            } else {
                                viewing = opened
                                messenger.flush(onlyContact = contact.id) // sendet die Öffnungsbestätigung
                            }
                        }
                    }
                }
            },
            overlay = { chatId ->
                val contact = contacts.firstOrNull { it.id == chatId }
                if (contact == null) {
                    TabBar(tab, { tab = it }, Modifier.align(Alignment.BottomCenter))
                } else {
                    ChatOverlay(
                        alias = contact.alias,
                        contactKey = contact.publicKey,
                        busy = busy,
                        onBack = { openChatId = null },
                        onSend = { text -> scope.launch { error = runCatching { messenger.sendText(contact.id, text) }.exceptionOrNull()?.let(::describe) } },
                        onCamera = { capturing = true },
                        onPick = { app.appLock.expectReturn(); picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                        onDeleteContact = { scope.launch { contactService.remove(contact.id); openChatId = null } },
                        ttlMillis = contact.ttlMillis,
                        onSetTtl = { ttl -> scope.launch { contactService.setTtl(contact.id, ttl) } },
                        note = contact.note,
                        verified = contact.verified,
                        onSaveContact = { alias, note ->
                            runCatching { contactService.rename(contact.id, alias); contactService.setNote(contact.id, note) }.exceptionOrNull()?.let(::describe)
                        },
                    )
                }
            },
        )

        // Hinweise oben: Netzwerkstatus und Fehler
        Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp, start = 16.dp, end = 16.dp)) {
            val banner = when (network) {
                NetworkStatus.BLOCKED -> "Netzzugriff für die App gesperrt. Einstellungen → Apps → PeerSnap → Netzwerkzugriff erlauben."
                NetworkStatus.OFFLINE -> "Kein Netzwerk. Nachrichten werden später gesendet."
                NetworkStatus.ONLINE -> null
            }
            Toast(error ?: banner, isError = error != null || network == NetworkStatus.BLOCKED)
        }

        GlassSheet(pairing, { pairing = false }) {
            when (stage) {
                PairStage.CHOOSE -> PairingChoice(NfcAvailability.of(context) != NfcAvailability.UNSUPPORTED, onNfc = { stage = PairStage.NFC }, onQr = { stage = PairStage.QR })
                PairStage.NFC -> Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TextButton(onClick = { stage = PairStage.CHOOSE }, modifier = Modifier.align(Alignment.Start)) { Text("‹ Zurück") }
                    PairingSection(state.node.publicKey(), contacts) { key, alias -> runCatching { contactService.add(key, alias, verified = true) }.exceptionOrNull()?.let(::describe) }
                }
                PairStage.QR -> Column(Modifier.padding(horizontal = 20.dp)) {
                    TextButton(onClick = { stage = PairStage.CHOOSE }) { Text("‹ Zurück") }
                    QrPairingPanel(state.node.publicKey(), contacts, { key, alias -> runCatching { contactService.add(key, alias, verified = true) }.exceptionOrNull()?.let(::describe) }) { onCode -> QrScanner(onCode) }
                }
            }
        }

        AnimatedVisibility(
            capturing && openContact != null,
            enter = slideInVertically(spring(stiffness = 400f)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            openContact?.let { c ->
                CaptureScreen(
                    outputDir = File(context.cacheDir, "media-tmp"),
                    onCaptured = { cap ->
                        capturing = false
                        enqueue(c.id) {
                            if (cap.isVideo) mediaSender.enqueueVideo(c.id, cap.uri, MediaSource.CAMERA, deleteInput = true)
                            else mediaSender.enqueueImage(c.id, cap.uri, MediaSource.CAMERA, deleteInput = true)
                        }
                    },
                    onClose = { capturing = false },
                )
            }
        }

        viewing?.let { v ->
            state.mediaStore?.let { store ->
                MediaViewerScreen(v, store, System::currentTimeMillis, onClose = { scope.launch { viewer.close(v.message.id) }; viewing = null })
            }
        }
        // Dialoge liegen über allem, auch über Betrachter und Kamera.
        DialogHost(dialogs)
    }
    }
}

@Composable
private fun Toast(text: String?, isError: Boolean) {
    AnimatedVisibility(text != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        Text(
            text.orEmpty(),
            Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
