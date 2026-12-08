package de.daffic.peersnap.media

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/**
 * Liest ein verschlüsseltes Medium wahlfrei und entschlüsselt on the fly: der Player bekommt Klartext nur im
 * Arbeitsspeicher, es entsteht nie eine Klartextdatei. Die [Uri] im [DataSpec] wird ignoriert.
 */
class EncryptedDataSource(private val store: EncryptedMediaStore, private val media: StoredMedia) : BaseDataSource(false) {
    private var channel: SeekableByteChannel? = null
    private var uri: Uri? = null
    private var remaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        close()
        transferInitializing(dataSpec)
        val opened = try {
            store.openChannel(media)
        } catch (e: IOException) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        try {
            val size = opened.size()
            if (dataSpec.position > size) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            opened.position(dataSpec.position)
            val available = size - dataSpec.position
            remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(dataSpec.length, available)
        } catch (e: Exception) {
            opened.close()
            throw if (e is DataSourceException) e else DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        channel = opened
        uri = dataSpec.uri
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val ch = checkNotNull(channel) { "Nicht geöffnet" }
        val n = try {
            ch.read(ByteBuffer.wrap(buffer, offset, minOf(length.toLong(), remaining).toInt()))
        } catch (e: IOException) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        if (n < 0) return C.RESULT_END_OF_INPUT
        remaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val ch = channel ?: return
        channel = null
        uri = null
        remaining = 0
        try {
            ch.close()
        } finally {
            transferEnded()
        }
    }

    class Factory(private val store: EncryptedMediaStore, private val media: StoredMedia) : DataSource.Factory {
        override fun createDataSource(): DataSource = EncryptedDataSource(store, media)
    }
}
