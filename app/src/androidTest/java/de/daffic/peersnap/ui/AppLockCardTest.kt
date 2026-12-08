package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.daffic.peersnap.applock.LockTimeouts
import de.daffic.peersnap.ui.settings.AppLockCard
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AppLockCardTest {
    @get:Rule val rule = createComposeRule()
    private val picks = mutableListOf<Long>()

    private fun show(current: Long) {
        picks.clear()
        rule.setContent { PeerSnapTheme { AppLockCard(current) { picks += it } } }
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)

    @Test fun showsAllOptionsWithLabels() {
        show(0)
        LockTimeouts.options.forEach {
            tag("lock-$it").assertIsDisplayed()
            rule.onNodeWithText(LockTimeouts.label(it), useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test fun marksCurrent() {
        show(5 * 60_000L)
        tag("lock-${5 * 60_000L}").assertIsSelected()
        tag("lock-0").assertIsNotSelected()
    }

    @Test fun picking_reportsValue() {
        show(0)
        tag("lock-${15 * 60_000L}").performClick()
        assertEquals(listOf(15 * 60_000L), picks)
    }

    @Test fun hint_explainsThatReceivingContinues() {
        show(0)
        tag("lock-hint").assertIsDisplayed()
    }
}
