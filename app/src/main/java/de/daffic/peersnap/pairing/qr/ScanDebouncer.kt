package de.daffic.peersnap.pairing.qr

/** Verhindert, dass derselbe Code in aufeinanderfolgenden Kameraframes mehrfach gemeldet wird. */
class ScanDebouncer(private val windowMs: Long = 2_000, private val clock: () -> Long = System::currentTimeMillis) {
    init {
        require(windowMs > 0) { "windowMs muss positiv sein" }
    }

    /** `true`, wenn [text] jetzt gemeldet werden soll. */
    fun accept(text: String): Boolean {
        val now = clock()
        if (text == lastText && now - lastAt < windowMs) return false
        lastText = text
        lastAt = now
        return true
    }

    private var lastText: String? = null
    private var lastAt = 0L
}
