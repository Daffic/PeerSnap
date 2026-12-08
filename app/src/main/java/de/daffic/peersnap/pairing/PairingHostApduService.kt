package de.daffic.peersnap.pairing

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

class PairingHostApduService : HostApduService() {
    override fun processCommandApdu(commandApdu: ByteArray, extras: Bundle?): ByteArray =
        PairingHub.handler?.process(commandApdu) ?: PairingApdu.SW_UNKNOWN_AID

    override fun onDeactivated(reason: Int) {
        PairingHub.handler?.onDeactivated()
    }
}
