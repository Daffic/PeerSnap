package de.daffic.peersnap.pairing

import android.content.Context
import android.nfc.NfcAdapter

enum class NfcAvailability { UNSUPPORTED, DISABLED, READY;
    companion object {
        fun of(context: Context): NfcAvailability {
            val adapter = NfcAdapter.getDefaultAdapter(context) ?: return UNSUPPORTED
            return if (adapter.isEnabled) READY else DISABLED
        }
    }
}
