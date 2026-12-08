package de.daffic.peersnap.ui.chats

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.widthIn
import de.daffic.peersnap.ui.glass.ContentMaxWidth
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.chats.ChatSummaries
import de.daffic.peersnap.chats.ChatSummary
import de.daffic.peersnap.chats.ChatTexts
import de.daffic.peersnap.chats.Preview
import de.daffic.peersnap.ui.glass.glass
import de.daffic.peersnap.ui.theme.Cyan
import de.daffic.peersnap.ui.theme.Pink
import de.daffic.peersnap.ui.theme.Violet
import java.time.ZoneId

/** Übersicht aller Chats; oben der Knopf zum Verbinden (Pairing). */
@Composable
fun ChatListScreen(
    chats: List<ChatSummary>,
    now: Long,
    onOpen: (contactId: Long) -> Unit,
    onPair: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = ContentMaxWidth).fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Chats", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                PressableCircle(onClick = onPair, modifier = Modifier.testTag("pair-button")) {
                    Icon(Icons.Default.Add, contentDescription = "Kontakt verbinden")
                }
            }
            val zone = remember { ZoneId.systemDefault() }
            LazyColumn(
                Modifier.fillMaxSize().testTag("chat-list"),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(chats, key = { it.contact.id }) { chat ->
                    ChatRow(chat, now, zone, onOpen, Modifier.animateItem())
                }
            }
        }
        AnimatedVisibility(
            visible = chats.isEmpty(),
            modifier = Modifier.align(Alignment.Center).testTag("empty-state"),
            enter = fadeIn() + slideInVertically { it / 8 },
        ) {
            Column(Modifier.padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Noch keine Chats", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Tippe oben auf +, um jemanden per NFC oder QR-Code zu verbinden.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ChatRow(chat: ChatSummary, now: Long, zone: ZoneId, onOpen: (Long) -> Unit, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "press")
    val unread = chat.unread > 0
    Row(
        modifier
            .scale(scale)
            .fillMaxWidth()
            .clickable(interactionSource = source, indication = null) { onOpen(chat.contact.id) }
            .testTag("chat-${chat.contact.id}")
            .semantics(mergeDescendants = true) {
                contentDescription = ChatTexts.rowDescription(
                    chat.contact.alias, ChatTexts.preview(chat.preview),
                    chat.lastAt?.let { ChatTexts.time(ChatSummaries.bucket(it, now, zone)) }, chat.unread,
                )
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(chat.contact.alias, chat.contact.publicKey)
        Column(Modifier.weight(1f)) {
            Text(
                chat.contact.alias,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (unread) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                ChatTexts.preview(chat.preview),
                style = MaterialTheme.typography.bodyMedium,
                color = if (unread) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (unread) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            chat.lastAt?.let {
                Text(
                    ChatTexts.time(ChatSummaries.bucket(it, now, zone)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(unread, enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) {
                UnreadBadge(chat.unread, Modifier.testTag("unread-${chat.contact.id}"))
            }
        }
    }
}

@Composable
private fun UnreadBadge(count: Int, modifier: Modifier = Modifier) {
    Box(
        modifier.size(22.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 99) "99+" else count.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

/** Runder Avatar mit Anfangsbuchstabe; die Farbe ergibt sich stabil aus dem Public Key. */
@Composable
fun Avatar(alias: String, key: String, size: androidx.compose.ui.unit.Dp = 52.dp, modifier: Modifier = Modifier) {
    val palette = listOf(Violet, Cyan, Pink, Color(0xFFFFB347), Color(0xFF5CE0A0))
    val a = palette[Math.floorMod(key.hashCode(), palette.size)]
    val b = palette[Math.floorMod(key.hashCode() / 7 + 1, palette.size)]
    Box(modifier.size(size).background(Brush.linearGradient(listOf(a, b)), CircleShape), contentAlignment = Alignment.Center) {
        Text(initialOf(alias), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

internal fun initialOf(alias: String): String = alias.trim().firstOrNull()?.uppercase() ?: "?"

/** Runder Glas-Knopf mit federnder Druck-Animation. */
@Composable
fun PressableCircle(onClick: () -> Unit, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 44.dp, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "circle")
    Box(
        modifier.size(size).scale(scale).glass(CircleShape).clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
