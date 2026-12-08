package de.daffic.peersnap.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.media.EncryptedDataSource
import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.media.ViewableMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Vollbild-Ansicht eines Mediums. Entschlüsselt wird nur im Speicher (kein Klartext auf dem Datenträger),
 * der Bildschirm ist gegen Screenshots gesperrt. Schließt sich automatisch, wenn der Timer abläuft.
 */
@Composable
fun MediaViewerScreen(media: ViewableMedia, store: EncryptedMediaStore, clock: () -> Long, onClose: () -> Unit, modifier: Modifier = Modifier) {
    SecureWindow()
    var now by remember { mutableStateOf(clock()) }
    LaunchedEffect(media.expiresAt) {
        while (clock() < media.expiresAt) { now = clock(); delay(1_000) }
        onClose()
    }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        when (media.message.type) {
            MessageType.IMAGE -> ImageContent(media, store)
            MessageType.VIDEO -> VideoContent(media, store)
            MessageType.TEXT -> Unit
        }
        Column(Modifier.align(Alignment.TopStart).padding(16.dp)) {
            TextButton(onClick = onClose) { Text("Schließen", color = Color.White) }
            val left = ((media.expiresAt - now) / 1000).coerceAtLeast(0)
            Text(
                "Noch ${formatRemaining(left)} · " + if (media.viewsLeft > 0) "1 Replay übrig" else "letzte Ansicht",
                color = Color.White,
            )
        }
    }
}

@Composable
private fun ImageContent(media: ViewableMedia, store: EncryptedMediaStore) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, media) {
        value = withContext(Dispatchers.IO) { runCatching { store.openStream(media.stored).use { BitmapFactory.decodeStream(it) } }.getOrNull() }
    }
    bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        ?: Text("Bild wird geladen…", color = Color.White, modifier = Modifier.padding(16.dp))
}

@Composable
private fun VideoContent(media: ViewableMedia, store: EncryptedMediaStore) {
    val context = LocalContext.current
    val player = remember(media) {
        ExoPlayer.Builder(context).build().apply {
            setMediaSource(ProgressiveMediaSource.Factory(EncryptedDataSource.Factory(store, media.stored)).createMediaSource(MediaItem.fromUri(Uri.EMPTY)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView({ PlayerView(it).apply { this.player = player } }, Modifier.fillMaxSize())
}

/** Sperrt Screenshots und Bildschirmaufnahmen, solange der Composable im Baum ist. */
@Composable
fun SecureWindow() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun formatRemaining(seconds: Long): String = when {
    seconds >= 3600 -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
    seconds >= 60 -> "${seconds / 60} min ${seconds % 60} s"
    else -> "$seconds s"
}
