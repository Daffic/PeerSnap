package de.daffic.peersnap.ui.chats

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import de.daffic.peersnap.chats.LinkFinder

/** Nachrichtentext mit anklickbaren Links ([LinkFinder]). Der Text selbst bleibt unverändert. */
fun linkify(text: String, styles: TextLinkStyles? = null): AnnotatedString = buildAnnotatedString {
    append(text)
    LinkFinder.find(text).forEach { addLink(LinkAnnotation.Url(it.url, styles), it.start, it.end) }
}
