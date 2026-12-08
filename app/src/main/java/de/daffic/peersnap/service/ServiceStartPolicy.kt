package de.daffic.peersnap.service

import de.daffic.peersnap.session.SessionState

enum class ServiceStart { PROMPT_UNLOCK, STOP }

/** Was der Dienst tut, wenn der Entsperrversuch beim Start nicht zu [SessionState.Unlocked] geführt hat. */
object ServiceStartPolicy {
    fun after(state: SessionState): ServiceStart =
        if (state == SessionState.AuthRequired) ServiceStart.PROMPT_UNLOCK else ServiceStart.STOP
}
