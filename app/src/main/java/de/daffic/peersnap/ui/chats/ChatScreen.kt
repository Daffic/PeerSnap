package de.daffic.peersnap.ui.chats

import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.SpanStyle
import androidx.compose.foundation.text.selection.SelectionContainer
import de.daffic.peersnap.chats.ChatTexts
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import de.daffic.peersnap.ui.glass.ContentMaxWidth
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.chats.BubbleModel
import de.daffic.peersnap.chats.MediaAction
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.chats.TtlOptions
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.ui.glass.GlassHost
import de.daffic.peersnap.ui.glass.GlassMenu
import de.daffic.peersnap.ui.glass.MenuItem
import de.daffic.peersnap.ui.pairing.AppDialog
import de.daffic.peersnap.ui.glass.glass
import de.daffic.peersnap.ui.theme.Cyan
import de.daffic.peersnap.ui.theme.Violet

private val OutgoingBrush = Brush.linearGradient(listOf(Violet, Color(0xFF5B7BFF)))

/** Klassischer Chat: Blasen links/rechts, unten Eingabeleiste mit Kamera und Galerie. */
@Composable
fun ChatScreen(
    alias: String,
    contactKey: String,
    bubbles: List<BubbleModel>,
    busy: Boolean,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onCamera: () -> Unit,
    onPick: () -> Unit,
    onMedia: (messageId: Long) -> Unit,
    onDeleteContact: () -> Unit,
    modifier: Modifier = Modifier,
    ttlMillis: Long? = null,
    onSetTtl: (Long?) -> Unit = {},
    note: String = "",
    verified: Boolean = false,
    onSaveContact: suspend (alias: String, note: String) -> String? = { _, _ -> null },
) {
    GlassHost(
        modifier = modifier.imePadding(),
        body = { ChatBody(bubbles, alias, onMedia) },
        overlay = { ChatOverlay(alias, contactKey, busy, onBack, onSend, onCamera, onPick, onDeleteContact, ttlMillis, onSetTtl, note, verified, onSaveContact) },
    )
}

/** Nachrichtenliste (liegt unter dem Glas der Leisten). */
@Composable
fun BoxScope.ChatBody(bubbles: List<BubbleModel>, alias: String = "Kontakt", onMedia: (Long) -> Unit) {
    val listState = rememberLazyListState()
    // Neueste Nachricht unten halten (reverseLayout): bei neuen Blasen nach unten gleiten.
    LaunchedEffect(bubbles.lastOrNull()?.id) { if (bubbles.isNotEmpty()) listState.animateScrollToItem(0) }
    LazyColumn(
        Modifier.align(Alignment.TopCenter).widthIn(max = ContentMaxWidth).fillMaxSize().testTag("messages"),
        state = listState,
        reverseLayout = true,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 120.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(bubbles.asReversed(), key = { it.id }) { b -> Bubble(b, alias, onMedia, Modifier.animateItem()) }
    }
    if (bubbles.isEmpty()) {
        Text(
            "Noch keine Nachrichten. Sag Hallo!",
            modifier = Modifier.align(Alignment.Center).testTag("chat-empty"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Obere Leiste und Eingabeleiste aus Glas. */
@Composable
fun BoxScope.ChatOverlay(
    alias: String,
    contactKey: String,
    busy: Boolean,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onCamera: () -> Unit,
    onPick: () -> Unit,
    onDeleteContact: () -> Unit,
    ttlMillis: Long? = null,
    onSetTtl: (Long?) -> Unit = {},
    note: String = "",
    verified: Boolean = false,
    onSaveContact: suspend (alias: String, note: String) -> String? = { _, _ -> null },
) {
    var menu by remember { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var timer by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    TopBar(alias, contactKey, onBack, onMenu = { menu = true }, Modifier.align(Alignment.TopCenter))
    InputBar(busy, onSend, onCamera, onPick, Modifier.align(Alignment.BottomCenter))
    GlassMenu(menu, { menu = false }, listOf(
        MenuItem("Kontakt-Details", "menu-details") { details = true },
        MenuItem(TtlOptions.menuLabel(ttlMillis, MessagePolicy.DEFAULT_TTL_MILLIS), "menu-timer") { timer = true },
        MenuItem("Kontakt löschen", "menu-delete", destructive = true) { confirm = true },
    ))
    if (details) ContactDetailDialog(alias, note, contactKey, verified, onSaveContact, onDismiss = { details = false })
    if (timer) TtlDialog(ttlMillis, MessagePolicy.DEFAULT_TTL_MILLIS, onSetTtl, onDismiss = { timer = false })
    if (confirm) {
        AppDialog(
            title = "Kontakt löschen?",
            onDismiss = { confirm = false },
            confirmLabel = "Löschen",
            onConfirm = { confirm = false; onDeleteContact() },
            confirmTag = "delete-confirm",
            dismissTag = "delete-cancel",
            destructive = true,
        ) {
            Text("$alias und alle Nachrichten und Medien dieses Chats werden unwiderruflich gelöscht.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Bubble(b: BubbleModel, alias: String, onMedia: (Long) -> Unit, modifier: Modifier) {
    val out = b.outgoing
    val shape = RoundedCornerShape(
        topStart = 22.dp, topEnd = 22.dp,
        bottomStart = if (out) 22.dp else 6.dp, bottomEnd = if (out) 6.dp else 22.dp,
    )
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val maxBubble = maxWidth * 0.78f
        Column(
            Modifier.align(if (out) Alignment.CenterEnd else Alignment.CenterStart),
            horizontalAlignment = if (out) Alignment.End else Alignment.Start,
        ) {
            Column(
                Modifier
                    .widthIn(max = maxBubble)
                    .testTag("bubble-${b.id}")
                    .semantics(mergeDescendants = true) { contentDescription = ChatTexts.bubbleDescription(b, alias) }
                    .let { if (out) it.background(OutgoingBrush, shape) else it.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f), shape) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val onColor = if (out) Color.White else MaterialTheme.colorScheme.onSurface
                b.text?.let { text ->
                    val linkStyles = TextLinkStyles(SpanStyle(color = onColor, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium))
                    // Lang drücken markiert und kopiert Text; Links öffnen im Browser (nur http/https, siehe LinkFinder).
                    SelectionContainer { Text(remember(text, onColor) { linkify(text, linkStyles) }, color = onColor, style = MaterialTheme.typography.bodyLarge) }
                }
                b.mediaLabel?.let { label ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(if (b.type == MessageType.VIDEO) Icons.Default.PlayCircle else Icons.Default.Image, null, tint = onColor)
                        Text(label, color = onColor, fontWeight = FontWeight.Medium)
                    }
                }
                b.action?.let { action -> MediaButton(b.id, if (action == MediaAction.VIEW) "Ansehen" else "Replay", onMedia) }
            }
            b.status?.let {
                Text(
                    it,
                    modifier = Modifier.padding(top = 3.dp, end = 4.dp).testTag("status-${b.id}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MediaButton(id: Long, label: String, onMedia: (Long) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "media")
    Box(
        Modifier
            .scale(scale)
            .testTag("media-$id")
            .background(Brush.linearGradient(listOf(Violet, Cyan)), RoundedCornerShape(50))
            .clickable(interactionSource = source, indication = null) { onMedia(id) }
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) { Text(label, color = Color.White, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun TopBar(alias: String, key: String, onBack: () -> Unit, onMenu: () -> Unit, modifier: Modifier) {
    Row(
        modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = ContentMaxWidth).fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTap(Modifier.testTag("back"), onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
        Avatar(alias, key, size = 38.dp)
        Text(alias, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        IconTap(Modifier.testTag("menu"), onClick = onMenu) { Icon(Icons.Default.MoreVert, "Menü") }
    }
}

@Composable
private fun InputBar(busy: Boolean, onSend: (String) -> Unit, onCamera: () -> Unit, onPick: () -> Unit, modifier: Modifier) {
    var input by rememberSaveable { mutableStateOf("") }
    val canSend = input.isNotBlank()
    Column(modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = ContentMaxWidth)) {
        AnimatedVisibility(busy, enter = fadeIn(), exit = fadeOut()) {
            Text("Wird verarbeitet…", Modifier.padding(start = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(30.dp)).padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTap(Modifier.testTag("camera"), enabled = !busy, onClick = onCamera) { Icon(Icons.Default.PhotoCamera, "Kamera") }
            IconTap(Modifier.testTag("gallery"), enabled = !busy, onClick = onPick) { Icon(Icons.Default.PhotoLibrary, "Galerie") }
            Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                if (input.isEmpty()) Text("Nachricht", color = MaterialTheme.colorScheme.onSurfaceVariant)
                BasicTextField(
                    input, { input = it },
                    Modifier.fillMaxWidth().testTag("input"),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 4,
                )
            }
            val bg by animateColorAsState(if (canSend) Violet else MaterialTheme.colorScheme.surfaceVariant, label = "send")
            val s by animateFloatAsState(if (canSend) 1f else 0.9f, spring(dampingRatio = 0.5f), label = "sendScale")
            IconTap(
                Modifier.testTag("send").scale(s).background(bg, CircleShape),
                enabled = canSend,
                onClick = { onSend(input); input = "" },
            ) { Icon(Icons.AutoMirrored.Filled.Send, "Senden", tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Runde Tippfläche mit Pfeil-/Icon-Inhalt; `enabled` wird auch für Tests sichtbar (Semantik). */
@Composable
internal fun IconTap(modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.material3.IconButton(onClick = onClick, enabled = enabled, modifier = modifier.size(44.dp)) { content() }
}
