package de.daffic.peersnap.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ThemeAndPairingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // --- Textfarbe ohne Surface/Scaffold ---

    @Test fun contentColor_followsTheme_inDarkMode() {
        var content = Color.Unspecified
        var onBackground = Color.Unspecified
        rule.setContent {
            PeerSnapTheme(darkTheme = true) {
                content = LocalContentColor.current
                onBackground = MaterialTheme.colorScheme.onBackground
            }
        }
        assertEquals(onBackground, content)
        assert(content != Color.Black)
    }

    @Test fun contentColor_followsTheme_inLightMode() {
        var content = Color.Unspecified
        var onBackground = Color.Unspecified
        rule.setContent {
            PeerSnapTheme(darkTheme = false) {
                content = LocalContentColor.current
                onBackground = MaterialTheme.colorScheme.onBackground
            }
        }
        assertEquals(onBackground, content)
    }

    // --- PairingSection im Bottom-Sheet (dort ist LocalContext keine Activity) ---

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun pairingSection_inBottomSheet_doesNotCrash() {
        rule.setContent {
            PeerSnapTheme {
                ModalBottomSheet(onDismissRequest = {}) {
                    PairingSection(ownKey = "k".repeat(64), contacts = emptyList(), onAdd = { _, _ -> null })
                }
            }
        }
        rule.onNodeWithText("NFC-Kopplung", useUnmergedTree = true).assertIsDisplayed()
    }
}
