package de.daffic.peersnap.messaging

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Treibt den Postausgang: ruft [flush] sofort, danach alle [intervalMs] und bei jedem [poke] auf
 * (z. B. wenn das Netz zurückkommt). Fehler in [flush] stoppen die Schleife nicht.
 */
class FlushLoop(
    private val intervalMs: Long,
    private val onError: (Throwable) -> Unit = {},
    private val flush: suspend () -> Unit,
) {
    private val pokes = Channel<Unit>(Channel.CONFLATED)

    /** Wecht die Schleife; mehrere Aufrufe während eines Durchlaufs ergeben nur einen weiteren. */
    fun poke() {
        pokes.trySend(Unit)
    }

    suspend fun run(): Nothing {
        while (true) {
            try {
                flush()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
            withTimeoutOrNull(intervalMs) { pokes.receive() }
        }
    }
}
