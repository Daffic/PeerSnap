package de.daffic.peersnap.ui

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode

fun SemanticsNodeInteraction.performScrollToNodeCompat(tag: String) = performScrollToNode(hasTestTag(tag))
