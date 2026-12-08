package de.daffic.peersnap.pairing

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.util.Log
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Führt die NFC-Kopplung aus, solange sie gestartet ist: wechselt zwischen Reader-Modus und
 * Karte (HCE) und meldet den Key des Gegenübers in [peerKeys] (egal ob als Reader oder Karte).
 */
class PairingCoordinator(
    private val activity: Activity,
    private val ownKey: String,
    private val scope: CoroutineScope,
    private val switcher: RoleSwitcher = RoleSwitcher(Random.Default, 250, 700),
) {
    private val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(activity)
    private val _peerKeys = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val peerKeys: SharedFlow<String> = _peerKeys
    private var job: Job? = null

    fun start() {
        if (job != null || adapter == null) return
        PairingHub.handler = PairingCardHandler({ ownKey }, { _peerKeys.tryEmit(it) })
        job = scope.launch {
            while (isActive) {
                val slot = switcher.next()
                when (slot.role) {
                    PairingRole.READER -> enableReader()
                    PairingRole.CARD -> adapter.disableReaderMode(activity)
                }
                delay(slot.durationMs)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        PairingHub.handler = null
        adapter?.disableReaderMode(activity)
    }

    private fun enableReader() {
        adapter?.enableReaderMode(
            activity,
            ::onTag,
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
            null,
        )
    }

    // Läuft auf einem NFC-Thread.
    private fun onTag(tag: Tag) {
        val iso = IsoDep.get(tag) ?: return
        try {
            iso.connect()
            iso.timeout = 3000
            _peerKeys.tryEmit(PairingReader.exchange(ownKey) { iso.transceive(it) })
        } catch (e: Exception) {
            // Fremdes Tag, Verbindung verloren oder Protokollfehler: ignorieren, der nächste Tap versucht es neu.
            Log.d(TAG, "Kopplung fehlgeschlagen: ${e.message}")
        } finally {
            runCatching { iso.close() }
        }
    }

    private companion object { const val TAG = "PairingCoordinator" }
}
