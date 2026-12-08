package de.daffic.peersnap.messaging

import java.security.SecureRandom

/** 16 zufällige Bytes, im Envelope als Bytes, in der DB als 32 Hex-Zeichen. */
object MessageId {
    private const val SIZE = 16
    private val random = SecureRandom()

    fun random(): ByteArray = ByteArray(SIZE).also(random::nextBytes)

    fun newHex(): String = toHex(random())

    fun toHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun fromHex(hex: String): ByteArray {
        require(Regex("[0-9a-f]{${SIZE * 2}}").matches(hex)) { "Ungültige Message-ID: '$hex'" }
        return ByteArray(SIZE) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
