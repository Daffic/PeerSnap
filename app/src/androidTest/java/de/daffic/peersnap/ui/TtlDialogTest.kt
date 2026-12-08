package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.daffic.peersnap.chats.TtlOptions
import de.daffic.peersnap.ui.chats.TtlDialog
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TtlDialogTest {
    @get:Rule val rule = createComposeRule()
    private val day = 86_400_000L
    private val picks = mutableListOf<Long?>()
    private var dismissed = 0

    private fun show(current: Long?) {
        picks.clear(); dismissed = 0
        rule.setContent { PeerSnapTheme { TtlDialog(current, day, { picks += it }, { dismissed++ }) } }
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)

    @Test fun showsAllOptions_andDefault() {
        show(null)
        TtlOptions.all.forEach { tag("ttl-$it").assertIsDisplayed() }
        tag("ttl-default").assertIsDisplayed()
        rule.onNodeWithText("Nachrichten verschwinden nach dieser Zeit, nachdem sie geöffnet wurden.", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun marksCurrentSelection() {
        show(7 * day)
        tag("ttl-${7 * day}").assertIsSelected()
        tag("ttl-$day").assertIsNotSelected()
        tag("ttl-default").assertIsNotSelected()
    }

    @Test fun nullMeansDefaultSelected() {
        show(null)
        tag("ttl-default").assertIsSelected()
    }

    @Test fun picking_reportsValue_andCloses() {
        show(null)
        tag("ttl-${TtlOptions.all.first()}").performClick()
        assertEquals(listOf<Long?>(TtlOptions.all.first()), picks)
        assertEquals(1, dismissed)
    }

    @Test fun pickingDefault_reportsNull() {
        show(day * 3)
        tag("ttl-default").performClick()
        assertEquals(listOf<Long?>(null), picks)
    }

    @Test fun cancel_dismissesWithoutPick() {
        show(null)
        tag("ttl-cancel").performClick()
        assertEquals(0, picks.size)
        assertEquals(1, dismissed)
    }
}
