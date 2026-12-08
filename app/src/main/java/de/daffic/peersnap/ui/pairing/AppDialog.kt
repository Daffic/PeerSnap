package de.daffic.peersnap.ui.pairing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.ColumnScope
import de.daffic.peersnap.ui.glass.HostedDialog
import de.daffic.peersnap.ui.glass.glass
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import de.daffic.peersnap.ui.theme.Cyan
import de.daffic.peersnap.ui.theme.Pink
import de.daffic.peersnap.ui.theme.Violet

/** Dialog im App-Stil (Glas-Karte, runde Knöpfe). Die Tags der Knöpfe bestimmt der Aufrufer. */
@Composable
fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String?,
    onConfirm: () -> Unit,
    confirmTag: String,
    dismissTag: String,
    destructive: Boolean = false,
    dismissLabel: String = "Abbrechen",
    content: @Composable () -> Unit,
) {
    val card: @Composable (Modifier) -> Unit = { base ->
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .then(base)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            content()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss, modifier = Modifier.testTag(dismissTag)) { Text(dismissLabel) }
                if (confirmLabel != null) Box(
                    Modifier
                        .testTag(confirmTag)
                        .clip(RoundedCornerShape(50))
                        .background(Brush.linearGradient(if (destructive) listOf(Color(0xFFFF5C7A), Pink) else listOf(Violet, Cyan)))
                        .clickable(role = Role.Button, onClick = onConfirm)
                        .padding(horizontal = 22.dp, vertical = 11.dp),
                ) { Text(confirmLabel, color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
    val shape = RoundedCornerShape(30.dp)
    // Bevorzugt im App-Fenster (Glas, FLAG_SECURE der Activity). Ohne Host als eigenes, gesichertes Fenster.
    val hosted = HostedDialog(onDismiss) {
        val colors = MaterialTheme.colorScheme
        card(Modifier.glass(shape, 0.6f).background(colors.surface.copy(alpha = 0.97f)))
    }
    if (hosted) return
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        val state = remember { MutableTransitionState(false).apply { targetState = true } }
        val colors = MaterialTheme.colorScheme
        AnimatedVisibility(state, enter = fadeIn() + scaleIn(spring(dampingRatio = 0.75f, stiffness = 500f), initialScale = 0.88f)) {
            card(
                Modifier
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(colors.surface.copy(alpha = 0.98f), colors.surfaceVariant.copy(alpha = 0.98f))))
                    .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.4f), Color.White.copy(alpha = 0.05f))), shape),
            )
        }
    }
}
