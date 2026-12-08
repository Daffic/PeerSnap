package de.daffic.peersnap.media

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Objects
import java.util.UUID

/** Verschlüsselte Mediendatei: [path] liegt im internen Speicher, [key] ist der Hex-Schlüssel (steht in der DB). */
data class StoredMedia(val path: String, val key: String)

/** Stückweiser Schreiber, siehe [EncryptedMediaStore.openWriter]. */
interface MediaWriter {
    fun write(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset)

    /** Schließt ab und macht die Datei sichtbar. Danach ist der Schreiber unbrauchbar. */
    fun finish(): StoredMedia

    /** Verwirft alles bisher Geschriebene. Mehrfach aufrufbar, auch nach finish() wirkungslos. */
    fun abort()
}

/**
 * Speichert Medien als AES-GCM-Streaming-Dateien (Tink, 64-KB-Segmente), pro Datei ein eigener Zufallsschlüssel.
 * Der Klartext berührt nie das Dateisystem. Der Dateiname dient als Associated Data: Umbenannte/vertauschte Dateien scheitern.
 */
class EncryptedMediaStore(private val dir: File) {
    private val random = SecureRandom()

    fun write(source: InputStream): StoredMedia {
        val writer = openWriter()
        try {
            val buffer = ByteArray(COPY_BUFFER)
            while (true) {
                val n = source.read(buffer)
                if (n < 0) break
                writer.write(buffer, 0, n)
            }
            return writer.finish()
        } catch (e: Exception) {
            writer.abort()
            throw e
        }
    }

    /** Schreibt ein Medium stückweise (z. B. beim Empfang in Chunks). Muss mit finish() oder abort() beendet werden. */
    fun openWriter(): MediaWriter {
        dir.mkdirs()
        val name = "${UUID.randomUUID()}.enc"
        val part = File(dir, "$name.part")
        val target = File(dir, name)
        val ikm = ByteArray(KEY_SIZE).also(random::nextBytes)
        val out = FileOutputStream(part)
        val encrypting = try {
            streaming(ikm).newEncryptingStream(out, name.toByteArray())
        } catch (e: Exception) {
            out.close()
            part.delete()
            throw e
        }
        return object : MediaWriter {
            private var state = State.OPEN

            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                check(state == State.OPEN) { "Schreiber ist beendet" }
                Objects.checkFromIndexSize(offset, length, bytes.size)
                encrypting.write(bytes, offset, length)
            }

            override fun finish(): StoredMedia {
                check(state == State.OPEN) { "Schreiber ist beendet" }
                try {
                    encrypting.close()
                    Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
                } catch (e: Exception) {
                    abort()
                    throw e
                }
                state = State.FINISHED
                return StoredMedia(target.path, toHex(ikm))
            }

            override fun abort() {
                if (state != State.OPEN) return
                state = State.ABORTED
                runCatching { encrypting.close() }
                part.delete()
                target.delete()
            }
        }
    }

    /** Löscht übrig gebliebene unfertige Dateien (nach Absturz oder Abbruch). Gibt die Zahl zurück. */
    fun deletePartials(): Int =
        dir.listFiles { f -> f.name.endsWith(PART_SUFFIX) }.orEmpty().count { it.delete() }

    /** Löscht die Datei eines Mediums. Fehlende Datei ist kein Fehler. */
    fun delete(media: StoredMedia) {
        Files.deleteIfExists(File(media.path).toPath())
    }

    /** Entschlüsselnder Strom. Manipulation, falscher Schlüssel oder Kürzung führen beim Lesen zu [IOException]. */
    fun openStream(media: StoredMedia): InputStream {
        val streaming = streaming(fromHex(media.key))
        val file = File(media.path)
        val input = FileInputStream(file)
        return try {
            streaming.newDecryptingStream(input, file.name.toByteArray())
        } catch (e: GeneralSecurityException) {
            input.close()
            throw IOException(e)
        }
    }

    /** Wahlfreier Zugriff auf den Klartext (z. B. für Videowiedergabe mit Spulen). */
    fun openChannel(media: StoredMedia): SeekableByteChannel {
        val streaming = streaming(fromHex(media.key))
        val file = File(media.path)
        val channel = FileChannel.open(file.toPath(), StandardOpenOption.READ)
        return try {
            streaming.newSeekableDecryptingChannel(channel, file.name.toByteArray())
        } catch (e: GeneralSecurityException) {
            channel.close()
            throw IOException(e)
        }
    }

    private fun streaming(ikm: ByteArray) =
        AesGcmHkdfStreaming(ikm, "HmacSha256", KEY_SIZE, SEGMENT_SIZE, 0)

    companion object {
        const val SEGMENT_SIZE = 64 * 1024
        private const val KEY_SIZE = 32
        private const val COPY_BUFFER = 8 * 1024
        private const val PART_SUFFIX = ".part"

        private enum class State { OPEN, FINISHED, ABORTED }

        private fun toHex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

        private fun fromHex(s: String): ByteArray {
            require(Regex("[0-9a-f]{${KEY_SIZE * 2}}").matches(s)) { "Ungültiger Dateischlüssel" }
            return ByteArray(KEY_SIZE) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        }
    }
}
