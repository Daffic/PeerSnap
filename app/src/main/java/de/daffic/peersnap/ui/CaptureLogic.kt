package de.daffic.peersnap.ui

import androidx.camera.video.VideoRecordEvent.Finalize

sealed interface RecordingOutcome {
    data object Success : RecordingOutcome
    data class Failure(val message: String) : RecordingOutcome
}

/** Reine Regeln der Videoaufnahme (ohne Kamera testbar). */
object CaptureLogic {
    /** Kürzer liefert der Encoder auf manchen Geräten keine gültigen Daten (Fehlercode 8). */
    const val MIN_RECORDING_MS = 1_000L

    fun canStop(elapsedMs: Long): Boolean = elapsedMs >= MIN_RECORDING_MS

    /** Bewertet das Ende einer Aufnahme anhand des CameraX-Fehlercodes ([Finalize]). */
    fun outcome(errorCode: Int): RecordingOutcome = when (errorCode) {
        Finalize.ERROR_NONE, Finalize.ERROR_DURATION_LIMIT_REACHED -> RecordingOutcome.Success
        Finalize.ERROR_NO_VALID_DATA -> RecordingOutcome.Failure("Aufnahme zu kurz, bitte etwas länger filmen (Code $errorCode)")
        Finalize.ERROR_INSUFFICIENT_STORAGE -> RecordingOutcome.Failure("Nicht genug Speicher frei (Code $errorCode)")
        Finalize.ERROR_SOURCE_INACTIVE -> RecordingOutcome.Failure("Aufnahme unterbrochen (Code $errorCode)")
        else -> RecordingOutcome.Failure("Video fehlgeschlagen (Code $errorCode)")
    }
}
