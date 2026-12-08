package de.daffic.peersnap.ui.pairing

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.pairing.qr.QrCode
import de.daffic.peersnap.pairing.qr.QrPayload
import de.daffic.peersnap.pairing.qr.QrScanResult

private enum class QrMode { SHOW, SCAN }

/** QR-Kopplung: eigenen Code zeigen oder den des Gegenübers scannen. */
@Composable
fun QrPairingPanel(
    ownKey: String,
    contacts: List<Contact>,
    onAdd: suspend (key: String, alias: String) -> String?,
    modifier: Modifier = Modifier,
    scanner: @Composable (onCode: (String) -> Unit) -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(QrMode.SHOW) }
    var pendingKey by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip("Mein Code", mode == QrMode.SHOW, Modifier.testTag("qr-mode-show")) { mode = QrMode.SHOW; message = null }
            ModeChip("Scannen", mode == QrMode.SCAN, Modifier.testTag("qr-mode-scan")) { mode = QrMode.SCAN; message = null }
        }
        AnimatedContent(
            mode,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.92f)) },
            label = "qrMode",
        ) { current ->
            when (current) {
                QrMode.SHOW -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QrImage(QrPayload.encode(ownKey))
                    Text(
                        "Die andere Person scannt diesen Code. Danach scannst du ihren.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                QrMode.SCAN -> Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).testTag("qr-scanner")) {
                    // Solange der Alias-Dialog offen ist, werden keine weiteren Codes angenommen.
                    scanner { text ->
                        if (pendingKey == null) {
                            when (val r = QrScanResult.classify(text, ownKey, contacts)) {
                                is QrScanResult.Valid -> { message = null; pendingKey = r.key }
                                QrScanResult.Invalid -> message = "Das ist kein PeerSnap-Code."
                                QrScanResult.Own -> message = "Das ist dein eigener Code."
                                is QrScanResult.Existing -> message = "Schon als Kontakt gespeichert: ${r.alias}"
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(message != null) {
            Text(message.orEmpty(), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }

    pendingKey?.let { key -> AddContactDialog(key, onAdd, onDismiss = { pendingKey = null }) }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, label = "chip")
    Text(
        label,
        modifier.clip(RoundedCornerShape(50)).background(bg).clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
    )
}

/** QR-Code auf weißer Karte (Scanner brauchen dunkle Module auf hellem Grund, auch im Dunkelmodus). */
@Composable
private fun QrImage(text: String) {
    val bitmap = remember(text) { QrBitmap.render(QrCode.encode(text), scale = 12) }
    Box(Modifier.fillMaxWidth(0.8f).aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(Color.White).padding(12.dp)) {
        Image(
            bitmap.asImageBitmap(), "QR-Code zum Verbinden",
            Modifier.fillMaxWidth().testTag("qr-image"), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None,
        )
    }
}

internal object QrBitmap {
    fun render(m: com.google.zxing.common.BitMatrix, scale: Int, dark: Int = android.graphics.Color.BLACK, light: Int = android.graphics.Color.WHITE): Bitmap {
        val w = m.width * scale
        val pixels = IntArray(w * m.height * scale)
        for (y in 0 until m.height * scale) for (x in 0 until w) pixels[y * w + x] = if (m[x / scale, y / scale]) dark else light
        return Bitmap.createBitmap(pixels, w, m.height * scale, Bitmap.Config.ARGB_8888)
    }
}
