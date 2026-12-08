package de.daffic.peersnap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.ui.theme.Pink
import de.daffic.peersnap.ui.viewer.ViewerTexts

enum class CaptureMode { PHOTO, VIDEO }

private val Scrim = Color.Black.copy(alpha = 0.45f)

@Composable
private fun RoundTap(tag: String, description: String, enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).background(Scrim, CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Bedienelemente über der Kameravorschau (zustandslos). */
@Composable
fun CaptureControls(
    mode: CaptureMode,
    recording: Boolean,
    elapsedMs: Long,
    error: String?,
    onMode: (CaptureMode) -> Unit,
    onShutter: () -> Unit,
    onFlip: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.TopCenter).fillMaxSize().statusBarsPadding().padding(16.dp)) {
            Box(Modifier.align(Alignment.TopStart)) { RoundTap("cap-close", "Schließen", true, onClose) { Icon(Icons.Default.Close, null, tint = Color.White) } }
            Box(Modifier.align(Alignment.TopEnd)) { RoundTap("cap-flip", "Kamera wechseln", !recording, onFlip) { Icon(Icons.Default.FlipCameraAndroid, null, tint = Color.White) } }
            if (recording) {
                Row(
                    Modifier.align(Alignment.TopCenter).testTag("cap-timer").background(Scrim, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(10.dp).background(Pink, CircleShape))
                    Text(ViewerTexts.clock(elapsedMs), color = Color.White, fontWeight = FontWeight.Medium)
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            error?.let {
                Text(it, Modifier.background(Scrim, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 8.dp), color = Color.White)
            }
            if (!recording) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip("cap-mode-photo", "Foto", mode == CaptureMode.PHOTO) { onMode(CaptureMode.PHOTO) }
                    ModeChip("cap-mode-video", "Video", mode == CaptureMode.VIDEO) { onMode(CaptureMode.VIDEO) }
                }
            }
            val enabled = mode == CaptureMode.PHOTO || !recording || CaptureLogic.canStop(elapsedMs)
            val description = when {
                mode == CaptureMode.PHOTO -> "Foto aufnehmen"
                recording -> "Aufnahme beenden"
                else -> "Video aufnehmen"
            }
            Box(
                Modifier.size(78.dp).alpha(if (enabled) 1f else 0.4f).border(4.dp, Color.White, CircleShape).padding(7.dp)
                    .background(if (mode == CaptureMode.VIDEO) Pink else Color.White, if (recording) RoundedCornerShape(14.dp) else CircleShape)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onShutter)
                    .testTag("cap-shutter").semantics { contentDescription = description },
            )
        }
    }
}

@Composable
private fun ModeChip(tag: String, label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier.testTag(tag)
            .background(if (selected) Color.White else Scrim, RoundedCornerShape(50))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        color = if (selected) Color.Black else Color.White,
        fontWeight = FontWeight.SemiBold,
    )
}
