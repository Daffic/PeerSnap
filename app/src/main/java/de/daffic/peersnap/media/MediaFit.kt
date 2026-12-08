package de.daffic.peersnap.media

data class Size(val width: Int, val height: Int)

/** Reine Rechenlogik für die Zielgrößen der Kompression. */
object MediaFit {
    /** Skaliert so, dass die lange Seite höchstens [maxSide] ist. Nie vergrößern, Seitenverhältnis bleibt, Seiten >= 1. */
    fun fitLongSide(width: Int, height: Int, maxSide: Int): Size {
        require(width > 0 && height > 0 && maxSide > 0) { "Maße müssen positiv sein" }
        val long = maxOf(width, height)
        if (long <= maxSide) return Size(width, height)
        val scale = maxSide.toDouble() / long
        return Size(
            maxOf(1, Math.round(width * scale).toInt()),
            maxOf(1, Math.round(height * scale).toInt()),
        )
    }

    /**
     * Zielhöhe für Videos (Breite folgt aus dem Seitenverhältnis), sodass die kurze Seite höchstens [maxShortSide]
     * ist. `null`, wenn nichts zu skalieren ist. Ergebnis ist gerade (H.264 verlangt gerade Maße).
     * [width]/[height] sind die Maße bei der Wiedergabe (Drehung schon berücksichtigt).
     */
    fun videoTargetHeight(width: Int, height: Int, maxShortSide: Int = 720): Int? {
        require(width > 0 && height > 0 && maxShortSide > 0) { "Maße müssen positiv sein" }
        if (minOf(width, height) <= maxShortSide) return null
        val scaled = height.toDouble() * maxShortSide / minOf(width, height)
        // auf die nächste gerade Zahl runden
        return (Math.round(scaled / 2.0) * 2).toInt()
    }
}
