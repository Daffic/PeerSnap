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
import de.daffic.peersnap.ui.viewer.VideoControls
import de.daffic.peersnap.ui.viewer.ViewerTexts
import de.daffic.peersnap.ui.viewer.ViewerChrome
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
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
        val left = ((media.expiresAt - now) / 1000).coerceAtLeast(0)
        ViewerChrome(ViewerTexts.info(left, media.viewsLeft), onClose, Modifier.align(Alignment.TopCenter))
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
private fun BoxScope.VideoContent(media: ViewableMedia, store: EncryptedMediaStore) {
    val context = LocalContext.current
    val player = remember(media) {
        ExoPlayer.Builder(context).build().apply {
            setMediaSource(ProgressiveMediaSource.Factory(EncryptedDataSource.Factory(store, media.stored)).createMediaSource(MediaItem.fromUri(Uri.EMPTY)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    var ended by remember(player) { mutableStateOf(false) }
    var position by remember(player) { mutableLongStateOf(0L) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                ended = state == Player.STATE_ENDED
                if (player.duration != C.TIME_UNSET) duration = player.duration
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            if (player.duration != C.TIME_UNSET) duration = player.duration
            delay(200)
        }
    }

    AndroidView(
        { PlayerView(it).apply { useController = false; this.player = player; setShutterBackgroundColor(android.graphics.Color.TRANSPARENT) } },
        Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { controlsVisible = !controlsVisible },
    )
    AnimatedVisibility(controlsVisible, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
        VideoControls(
            playing = playing, ended = ended, positionMs = position, durationMs = duration,
            onToggle = {
                when {
                    ended -> { player.seekTo(0); player.play() }
                    player.isPlaying -> player.pause()
                    else -> player.play()
                }
            },
            onSeek = { f -> if (duration > 0) { player.seekTo((f * duration).toLong()); position = (f * duration).toLong() } },
            modifier = Modifier.navigationBarsPadding(),
        )
    }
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

internal fun formatRemaining(seconds: Long): String = when {
    seconds >= 3600 -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
    seconds >= 60 -> "${seconds / 60} min ${seconds % 60} s"
    else -> "$seconds s"
}
