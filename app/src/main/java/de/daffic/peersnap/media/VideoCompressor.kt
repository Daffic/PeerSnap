package de.daffic.peersnap.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

class VideoTooLongException(val durationMs: Long, val maxMs: Long) :
    MediaCompressionException("Video ist zu lang ($durationMs ms, max. $maxMs ms)")

/**
 * Transkodiert Videos mit Media3 Transformer nach H.264 (+ AAC), kurze Seite höchstens [maxShortSide] Pixel,
 * Ziel-Bitrate [videoBitrate]. Längere Videos als [maxDurationMs] werden abgelehnt (nicht stillschweigend gekürzt).
 */
class VideoCompressor(
    private val context: Context,
    private val maxShortSide: Int = DEFAULT_MAX_SHORT_SIDE,
    private val videoBitrate: Int = DEFAULT_BITRATE,
    private val maxDurationMs: Long = DEFAULT_MAX_DURATION_MS,
) {
    init {
        require(maxShortSide > 0 && videoBitrate > 0 && maxDurationMs > 0) { "Parameter müssen positiv sein" }
    }

    /**
     * Schreibt das Ergebnis nach [output]. Bei Fehler oder Abbruch bleibt keine (Teil-)Datei zurück.
     * @throws VideoTooLongException bei Überschreiten der Maximaldauer
     * @throws MediaCompressionException wenn die Quelle kein lesbares Video ist oder die Kodierung scheitert
     */
    suspend fun compress(input: Uri, output: File) {
        val (width, height, durationMs) = probe(input)
        if (durationMs > maxDurationMs) throw VideoTooLongException(durationMs, maxDurationMs)

        // Erst in eine Zwischendatei schreiben: bei Fehler/Abbruch bleibt nie eine halbe Ausgabe liegen.
        val part = File(output.path + ".part")
        part.delete()
        try {
            withContext(Dispatchers.Main) { transcode(input, part, MediaFit.videoTargetHeight(width, height, maxShortSide)) }
            if (!part.renameTo(output)) {
                output.delete()
                if (!part.renameTo(output)) throw MediaCompressionException("Ausgabedatei konnte nicht geschrieben werden")
            }
        } finally {
            part.delete()
        }
    }

    private data class Probe(val width: Int, val height: Int, val durationMs: Long)

    /** Maße (nach Drehung) und Dauer; kein lesbares Video → [MediaCompressionException]. */
    private suspend fun probe(input: Uri): Probe = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, input)
            if (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") throw MediaCompressionException("Keine Videospur")
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            if (w == null || h == null || d == null || w <= 0 || h <= 0) throw MediaCompressionException("Video-Metadaten fehlen")
            val rotation = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) Probe(h, w, d) else Probe(w, h, d)
        } catch (e: MediaCompressionException) {
            throw e
        } catch (e: RuntimeException) { // setDataSource wirft IllegalArgumentException/RuntimeException bei Müll oder fehlender Datei
            throw MediaCompressionException("Video nicht lesbar", e)
        } finally {
            r.release()
        }
    }

    /** Muss auf dem Main-Thread laufen (Looper des Transformers). */
    private suspend fun transcode(input: Uri, output: File, targetHeight: Int?): Unit = suspendCancellableCoroutine { cont ->
        val encoder = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(videoBitrate).build())
            .build()
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoder)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (cont.isActive) cont.resume(Unit)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    if (cont.isActive) cont.resumeWithException(MediaCompressionException("Kodierung fehlgeschlagen: ${exportException.message}", exportException))
                }
            })
            .build()
        val videoEffects = if (targetHeight != null) listOf<Effect>(Presentation.createForHeight(targetHeight)) else emptyList()
        val item = EditedMediaItem.Builder(MediaItem.fromUri(input))
            .setEffects(Effects(emptyList(), videoEffects))
            .build()
        cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { transformer.cancel() } }
        try {
            transformer.start(item, output.path)
        } catch (e: RuntimeException) {
            if (cont.isActive) cont.resumeWithException(MediaCompressionException("Kodierung konnte nicht gestartet werden", e))
        }
    }

    companion object {
        const val DEFAULT_MAX_SHORT_SIDE = 720
        const val DEFAULT_BITRATE = 2_000_000
        const val DEFAULT_MAX_DURATION_MS = 60_000L
    }
}
