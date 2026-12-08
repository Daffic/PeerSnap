package de.daffic.peersnap.media

import android.content.Context
import android.net.Uri
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.messaging.Messenger
import android.util.Log
import de.daffic.peersnap.expiry.FileShredder
import de.daffic.peersnap.expiry.OverwriteFileShredder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Verbindet Aufnahme/Galerie mit dem Postausgang: komprimiert ein Bild oder Video und stellt es verschlüsselt
 * in die Queue. Klartext-Zwischendateien (Kompressionsergebnis, optional die Quelldatei der Kamera) werden immer gelöscht.
 */
class MediaSender(
    private val context: Context,
    private val messenger: Messenger,
    private val tempDir: File,
    private val images: ImageCompressor = ImageCompressor(),
    private val videos: VideoCompressor = VideoCompressor(context),
    private val shredder: FileShredder = OverwriteFileShredder(),
) {
    /**
     * @param deleteInput löscht die Quelldatei danach (Kamera-Aufnahmen), auch bei Fehlern; Galerie-Quellen nie.
     * @return ID der Nachricht im Postausgang
     * @throws MediaCompressionException wenn die Quelle nicht verarbeitbar ist, [IllegalArgumentException] bei unbekanntem Kontakt
     */
    suspend fun enqueueImage(contactId: Long, input: Uri, source: MediaSource, deleteInput: Boolean = false): Long = try {
        val webp = withContext(Dispatchers.Default) {
            images.compress { context.contentResolver.openInputStream(input) ?: throw IOException("Quelle nicht lesbar") }
        }
        messenger.enqueueMedia(contactId, MessageType.IMAGE, source, ByteArrayInputStream(webp))
    } finally {
        if (deleteInput) discard(input)
    }

    /** Wie [enqueueImage]; Videos über 60 s → [VideoTooLongException]. */
    suspend fun enqueueVideo(contactId: Long, input: Uri, source: MediaSource, deleteInput: Boolean = false): Long {
        tempDir.mkdirs()
        val temp = withContext(Dispatchers.IO) { File.createTempFile("video", ".mp4", tempDir) }
        try {
            videos.compress(input, temp)
            return withContext(Dispatchers.IO) { FileInputStream(temp).use { messenger.enqueueMedia(contactId, MessageType.VIDEO, source, it) } }
        } finally {
            // Das komprimierte Video liegt unverschlüsselt im Cache: überschreiben und löschen.
            withContext(NonCancellable + Dispatchers.IO) {
                shredQuietly(temp)
                if (deleteInput) discard(input)
            }
        }
    }

    /** Galerie-Auswahl: Typ aus dem MIME-Typ des Systems, Quelle ist immer GALLERY. */
    suspend fun enqueuePicked(contactId: Long, input: Uri): Long =
        when (kindOf(context.contentResolver.getType(input))) {
            MessageType.IMAGE -> enqueueImage(contactId, input, MediaSource.GALLERY)
            MessageType.VIDEO -> enqueueVideo(contactId, input, MediaSource.GALLERY)
            else -> throw IllegalArgumentException("Nur Bilder und Videos")
        }

    /** Entfernt die Quelle einer Kameraaufnahme (eigene Datei, nie die Galerie). */
    private fun discard(uri: Uri) {
        if (uri.scheme == "file") shredQuietly(File(requireNotNull(uri.path))) else runCatching { context.contentResolver.delete(uri, null, null) }
    }

    private fun shredQuietly(file: File) {
        try {
            shredder.shred(file.path)
        } catch (e: IOException) {
            Log.w(TAG, "Zwischendatei nicht vernichtet: ${e.message}")
            file.delete()
        }
    }

    companion object {
        private const val TAG = "MediaSender"

        /** IMAGE bzw. VIDEO für MIME-Typen mit Präfix image oder video, sonst `null`. */
        fun kindOf(mimeType: String?): MessageType? = when {
            mimeType == null -> null
            mimeType.startsWith("image/") -> MessageType.IMAGE
            mimeType.startsWith("video/") -> MessageType.VIDEO
            else -> null
        }
    }
}
