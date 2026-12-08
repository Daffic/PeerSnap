package de.daffic.peersnap.expiry

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

interface FileShredder {
    /**
     * Vernichtet die Datei unter [path].
     * @return true, wenn sie existierte und entfernt wurde; false, wenn sie schon fehlte.
     * @throws IOException wenn sie nicht entfernt werden konnte.
     */
    fun shred(path: String): Boolean
}

/**
 * Überschreibt die Datei mit Nullen und löscht sie. Best effort: auf Flash-Speicher garantiert das
 * Überschreiben keine physische Löschung. Den eigentlichen Schutz liefert die Verschlüsselung der Medien.
 */
class OverwriteFileShredder(private val bufferSize: Int = 8192) : FileShredder {
    init {
        require(bufferSize > 0) { "bufferSize muss > 0 sein" }
    }

    override fun shred(path: String): Boolean {
        val file = File(path)
        if (!file.exists()) return false
        if (!file.isFile) throw IOException("Keine reguläre Datei: $path")
        overwrite(file)
        if (!file.delete()) throw IOException("Löschen fehlgeschlagen: $path")
        return true
    }

    internal fun overwrite(file: File) {
        RandomAccessFile(file, "rw").use { raf ->
            val zeros = ByteArray(bufferSize)
            var remaining = raf.length()
            raf.seek(0)
            while (remaining > 0) {
                val n = minOf(zeros.size.toLong(), remaining).toInt()
                raf.write(zeros, 0, n)
                remaining -= n
            }
            raf.fd.sync()
        }
    }
}
