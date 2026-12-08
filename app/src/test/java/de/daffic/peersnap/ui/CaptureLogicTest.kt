package de.daffic.peersnap.ui

import androidx.camera.video.VideoRecordEvent.Finalize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureLogicTest {
    private fun failure(code: Int) = (CaptureLogic.outcome(code) as RecordingOutcome.Failure).message

    @Test fun cameraXConstants_areWhatWeAssume() {
        assertEquals(0, Finalize.ERROR_NONE)
        assertEquals(3, Finalize.ERROR_INSUFFICIENT_STORAGE)
        assertEquals(4, Finalize.ERROR_SOURCE_INACTIVE)
        assertEquals(8, Finalize.ERROR_NO_VALID_DATA)
        assertEquals(9, Finalize.ERROR_DURATION_LIMIT_REACHED)
    }

    @Test fun noError_andDurationLimit_areSuccess() {
        assertEquals(RecordingOutcome.Success, CaptureLogic.outcome(Finalize.ERROR_NONE))
        assertEquals(RecordingOutcome.Success, CaptureLogic.outcome(Finalize.ERROR_DURATION_LIMIT_REACHED))
    }

    @Test fun noValidData_meansTooShort_andShowsTheCode() {
        val m = failure(Finalize.ERROR_NO_VALID_DATA)
        assertTrue(m, m.contains("zu kurz"))
        assertTrue(m, m.contains("Code 8"))
    }

    @Test fun storageAndInterruption_haveOwnMessages() {
        assertTrue(failure(Finalize.ERROR_INSUFFICIENT_STORAGE).contains("Speicher"))
        assertTrue(failure(Finalize.ERROR_SOURCE_INACTIVE).contains("unterbrochen"))
    }

    @Test fun otherCodes_getGenericMessage_withCode() {
        for (code in listOf(Finalize.ERROR_UNKNOWN, Finalize.ERROR_ENCODING_FAILED, Finalize.ERROR_RECORDER_ERROR, Finalize.ERROR_INVALID_OUTPUT_OPTIONS, Finalize.ERROR_FILE_SIZE_LIMIT_REACHED, 99)) {
            val m = failure(code)
            assertTrue("$code: $m", m.contains("fehlgeschlagen"))
            assertTrue("$code: $m", m.contains("Code $code"))
        }
    }

    @Test fun canStop_onlyAfterTheMinimumDuration() {
        assertFalse(CaptureLogic.canStop(0))
        assertFalse(CaptureLogic.canStop(CaptureLogic.MIN_RECORDING_MS - 1))
        assertTrue(CaptureLogic.canStop(CaptureLogic.MIN_RECORDING_MS))
        assertTrue(CaptureLogic.canStop(60_000))
    }
}
