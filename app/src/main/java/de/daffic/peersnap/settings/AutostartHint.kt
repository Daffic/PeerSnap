package de.daffic.peersnap.settings

/**
 * Manche Hersteller (Xiaomi/HyperOS u. a.) blockieren den Boot-Start per Systemschalter "Autostart".
 * Der Zustand ist nicht auslesbar und ein Direktlink nicht stabil: wir zeigen nur einen Hinweis.
 */
object AutostartHint {
    private val RESTRICTIVE = setOf("xiaomi", "redmi", "poco", "huawei", "honor", "oppo", "realme", "vivo")

    fun applies(manufacturer: String, dismissed: Boolean): Boolean =
        !dismissed && manufacturer.trim().lowercase() in RESTRICTIVE
}
