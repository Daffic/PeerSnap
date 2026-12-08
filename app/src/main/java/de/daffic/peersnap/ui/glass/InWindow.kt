package de.daffic.peersnap.ui.glass

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Gemeinsamer Ort für Dialoge, die im App-Fenster gezeichnet werden (Glas-Unschärfe, FLAG_SECURE gilt). */
class DialogHostState {
    internal val entries = mutableStateListOf<DialogEntry>()
}

internal class DialogEntry(card: @Composable () -> Unit, onDismiss: () -> Unit) {
    var card by mutableStateOf(card)
    var onDismiss by mutableStateOf(onDismiss)
}

val LocalDialogHost = staticCompositionLocalOf<DialogHostState?> { null }

/** Registriert [card] beim Host, solange diese Komposition lebt. Ohne Host liefert die Funktion `false`. */
@Composable
internal fun HostedDialog(onDismiss: () -> Unit, card: @Composable () -> Unit): Boolean {
    val host = LocalDialogHost.current ?: return false
    val entry = remember(host) { DialogEntry(card, onDismiss) }
    SideEffect { entry.card = card; entry.onDismiss = onDismiss }
    DisposableEffect(entry) {
        host.entries.add(entry)
        onDispose { host.entries.remove(entry) }
    }
    return true
}

private val NoRipple get() = MutableInteractionSource()

/** Zeichnet alle registrierten Dialoge über dem Inhalt: Scrim, zentrierte Karte, Zurück schließt den obersten. */
@Composable
fun DialogHost(state: DialogHostState, modifier: Modifier = Modifier) {
    val top = state.entries.lastOrNull() ?: return
    BackHandler { top.onDismiss() }
    Box(modifier.fillMaxSize()) {
        val alpha by animateFloatAsState(0.45f, label = "scrim")
        Box(
            Modifier.fillMaxSize().testTag("dialog-scrim").background(Color.Black.copy(alpha = alpha))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { top.onDismiss() },
        )
        Box(Modifier.fillMaxSize().imePadding().statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.Center) {
            Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) { top.card() }
        }
    }
}

data class MenuItem(val label: String, val tag: String, val destructive: Boolean = false, val onClick: () -> Unit)

/** Kleines Glas-Menü oben rechts (z. B. hinter den drei Punkten). Außerhalb tippen schließt es. */
@Composable
fun GlassMenu(visible: Boolean, onDismiss: () -> Unit, items: List<MenuItem>, modifier: Modifier = Modifier) {
    if (visible) BackHandler(onBack = onDismiss)
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().testTag("menu-scrim")
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visible, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 56.dp, end = 12.dp),
            enter = fadeIn() + scaleIn(spring(dampingRatio = 0.8f, stiffness = 600f), initialScale = 0.8f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)),
            exit = fadeOut() + scaleOut(targetScale = 0.9f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)),
        ) {
            val shape = RoundedCornerShape(20.dp)
            Column(
                Modifier.width(IntrinsicSize.Max).glass(shape, 0.5f)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)).padding(vertical = 6.dp),
            ) {
                items.forEach { item ->
                    Text(
                        item.label,
                        Modifier.fillMaxWidth().testTag(item.tag)
                            .clickable(role = Role.Button) { onDismiss(); item.onClick() }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        color = if (item.destructive) Color(0xFFFF5C7A) else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** Glas-Sheet von unten im App-Fenster. Das Scrim (Tag `sheet-scrim`) schließt es. */
@Composable
fun GlassSheet(visible: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (visible) BackHandler(onBack = onDismiss)
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().testTag("sheet-scrim").background(Color.Black.copy(alpha = 0.45f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visible, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(stiffness = 400f)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
            Column(
                Modifier.fillMaxWidth().glass(shape, 0.6f)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .navigationBarsPadding().imePadding().padding(top = 12.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.width(40.dp).padding(vertical = 2.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f), RoundedCornerShape(50)).padding(vertical = 2.dp))
                content()
            }
        }
    }
}
