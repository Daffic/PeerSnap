package de.daffic.peersnap.chats

import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatBubblesTest {
    private val now = 1_000_000_000_000L
    private val day = 24 * 60 * 60 * 1000L
    private var next = 1L

    private fun msg(
        dir: Direction,
        type: MessageType = MessageType.TEXT,
        at: Long = now - 1000,
        opened: Long? = null,
        status: MessageStatus = if (dir == Direction.INCOMING) MessageStatus.RECEIVED else MessageStatus.DELIVERED,
        views: Int = 0,
        source: MediaSource? = if (type == MessageType.TEXT) null else MediaSource.CAMERA,
        content: String = "hi",
    ) = Message(
        id = next++, contactId = 1, direction = dir, type = type, source = source, status = status, content = content,
        createdAt = at, openedAt = opened, ttlMillis = day, viewCount = views,
    )

    private fun one(m: Message) = ChatBubbles.build(listOf(m), now).single()

    @Test fun text_incomingLeft_outgoingRight() {
        assertEquals(false, one(msg(Direction.INCOMING)).outgoing)
        assertEquals(true, one(msg(Direction.OUTGOING)).outgoing)
        assertEquals("hi", one(msg(Direction.INCOMING)).text)
        assertNull(one(msg(Direction.INCOMING)).mediaLabel)
        assertNull(one(msg(Direction.INCOMING)).action)
    }

    @Test fun outgoingStatus_forText() {
        assertEquals("Wartet…", one(msg(Direction.OUTGOING, status = MessageStatus.PENDING)).status)
        assertEquals("Zugestellt", one(msg(Direction.OUTGOING)).status)
        assertEquals("Gelesen", one(msg(Direction.OUTGOING, opened = now - 5)).status)
        assertNull(one(msg(Direction.INCOMING)).status)
    }

    @Test fun outgoingStatus_forMedia_saysOpened() {
        assertEquals("Geöffnet", one(msg(Direction.OUTGOING, MessageType.IMAGE, opened = now - 5)).status)
        assertEquals("Wartet…", one(msg(Direction.OUTGOING, MessageType.VIDEO, status = MessageStatus.PENDING)).status)
    }

    @Test fun outgoingMedia_hasLabelButNoAction() {
        val b = one(msg(Direction.OUTGOING, MessageType.IMAGE))
        assertEquals("Foto", b.mediaLabel)
        assertNull(b.action)
        assertNull(b.text)
    }

    @Test fun incomingMedia_firstViewThenReplayThenNothing() {
        assertEquals(MediaAction.VIEW, one(msg(Direction.INCOMING, MessageType.IMAGE)).action)
        assertEquals(MediaAction.REPLAY, one(msg(Direction.INCOMING, MessageType.VIDEO, opened = now - 10, views = 1)).action)
        assertNull(one(msg(Direction.INCOMING, MessageType.VIDEO, opened = now - 10, views = 2)).action)
    }

    @Test fun incomingMedia_labels_andGalleryMark() {
        assertEquals("Foto", one(msg(Direction.INCOMING, MessageType.IMAGE)).mediaLabel)
        assertEquals("Video", one(msg(Direction.INCOMING, MessageType.VIDEO)).mediaLabel)
        assertEquals("Foto · aus Galerie", one(msg(Direction.INCOMING, MessageType.IMAGE, source = MediaSource.GALLERY)).mediaLabel)
        assertEquals("Video · aus Galerie", one(msg(Direction.INCOMING, MessageType.VIDEO, source = MediaSource.GALLERY)).mediaLabel)
    }

    @Test fun expiredMessages_areHidden_freshOnesStay() {
        val gone = msg(Direction.INCOMING, opened = now - 2 * day, at = now - 3 * day)
        val kept = msg(Direction.INCOMING, opened = now - 10)
        assertEquals(listOf(kept.id), ChatBubbles.build(listOf(gone, kept), now).map { it.id })
    }

    @Test fun orderedByTimeThenId_evenIfInputIsShuffled() {
        val a = msg(Direction.INCOMING, at = now - 300)
        val b = msg(Direction.OUTGOING, at = now - 100)
        val c = msg(Direction.INCOMING, at = now - 100)
        assertEquals(listOf(a.id, b.id, c.id), ChatBubbles.build(listOf(c, a, b), now).map { it.id })
    }

    @Test fun emptyInput_givesEmptyList() = assertEquals(emptyList<BubbleModel>(), ChatBubbles.build(emptyList(), now))

    @Test fun viewedByTimerExpiry_mediaWithExhaustedViews_staysVisibleUntilExpiry() {
        val b = one(msg(Direction.INCOMING, MessageType.IMAGE, opened = now - 10, views = 2, content = ""))
        assertNull(b.action)
        assertEquals("Foto", b.mediaLabel)
    }
}
