package de.daffic.peersnap.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import de.daffic.peersnap.contacts.DuplicateContactException
import de.daffic.peersnap.media.MediaCompressionException
import de.daffic.peersnap.media.VideoTooLongException
import uniffi.peersnap_core.CoreException

/** Verständliche Fehlertexte für die Oberfläche. */
internal fun describe(e: Throwable): String = when (e) {
    is DuplicateContactException -> "Dieser Kontakt existiert bereits."
    is CoreException.InvalidPublicKey -> "Ungültiger Public Key."
    is VideoTooLongException -> "Das Video ist länger als 60 Sekunden."
    is MediaCompressionException -> "Die Datei konnte nicht verarbeitet werden."
    is IllegalArgumentException -> e.message ?: "Ungültige Eingabe."
    else -> "Fehler: ${e.message ?: e::class.simpleName}"
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
}

/**
 * Die Activity hinter einem Context. In Dialogen und Bottom-Sheets ist `LocalContext` nur ein
 * ContextWrapper, ein direkter Cast auf Activity stürzt dort ab.
 */
internal tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
