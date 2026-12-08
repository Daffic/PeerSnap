package de.daffic.peersnap.ui

import de.daffic.peersnap.ui.shell.BackNavigation
import de.daffic.peersnap.ui.shell.NavState
import de.daffic.peersnap.ui.shell.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackNavigationTest {
    private fun back(s: NavState) = BackNavigation.onBack(s)

    @Test fun rootOfChatsTab_leavesTheApp() = assertNull(back(NavState()))

    @Test fun openChat_returnsToList() {
        assertEquals(NavState(), back(NavState(openChatId = 7)))
    }

    @Test fun settingsTab_returnsToChatsTab() {
        assertEquals(NavState(tab = Tab.CHATS), back(NavState(tab = Tab.SETTINGS)))
    }

    @Test fun pairingSheet_closesFirst_keepingTheChat() {
        assertEquals(NavState(openChatId = 7), back(NavState(openChatId = 7, pairing = true)))
        assertEquals(NavState(tab = Tab.SETTINGS), back(NavState(tab = Tab.SETTINGS, pairing = true)))
    }

    @Test fun camera_closesBeforeTheChat() {
        assertEquals(NavState(openChatId = 7), back(NavState(openChatId = 7, capturing = true)))
    }

    @Test fun mediaViewer_closesBeforeEverythingElse() {
        val all = NavState(tab = Tab.SETTINGS, openChatId = 7, pairing = true, capturing = true, viewing = true)
        val s1 = back(all)!!
        assertEquals(false, s1.viewing)
        assertEquals(true, s1.capturing)
        val s2 = back(s1)!!
        assertEquals(false, s2.capturing)
        assertEquals(true, s2.pairing)
        val s3 = back(s2)!!
        assertEquals(false, s3.pairing)
        assertEquals(7L, s3.openChatId)
        val s4 = back(s3)!!
        assertNull(s4.openChatId)
        assertEquals(Tab.SETTINGS, s4.tab)
        val s5 = back(s4)!!
        assertEquals(Tab.CHATS, s5.tab)
        assertNull(back(s5))
    }

    @Test fun chatOpenedOnSettingsTab_keepsTheTab_whenClosed() {
        assertEquals(NavState(tab = Tab.SETTINGS), back(NavState(tab = Tab.SETTINGS, openChatId = 3)))
    }

    @Test fun repeatedBack_alwaysTerminates() {
        var s: NavState? = NavState(Tab.SETTINGS, 1, pairing = true, capturing = true, viewing = true)
        var steps = 0
        while (s != null && steps < 20) { s = back(s); steps++ }
        assertNull(s)
        assertEquals(6, steps)
    }
}
