package de.daffic.peersnap.service

import de.daffic.peersnap.session.SessionState
import org.junit.Assert.assertEquals
import org.junit.Test

class ServiceStartPolicyTest {
    @Test fun authRequired_promptsForUnlock() {
        assertEquals(ServiceStart.PROMPT_UNLOCK, ServiceStartPolicy.after(SessionState.AuthRequired))
    }

    @Test fun statesThatNeedNoPromptAreStoppedSilently() {
        for (s in listOf(
            SessionState.DeviceNotSecure,
            SessionState.KeyInvalidated,
            SessionState.Corrupted,
            SessionState.StartFailed("x"),
            SessionState.Locked,
        )) {
            assertEquals(s.toString(), ServiceStart.STOP, ServiceStartPolicy.after(s))
        }
    }
}
