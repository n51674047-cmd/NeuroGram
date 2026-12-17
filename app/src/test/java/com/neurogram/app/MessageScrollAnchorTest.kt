package com.neurogram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageScrollAnchorTest {
    @Test
    fun restoresSameMessageAtItsNewIndexAfterOlderRowsArePrepended() {
        val anchor = MessageScrollAnchor("message-125", 24)
        val currentItems = listOf(
            MessageAnchorTarget("message-075", 1),
            MessageAnchorTarget("message-100", 3),
            MessageAnchorTarget("message-125", 5)
        )

        assertEquals(5 to 24, resolveMessageScrollAnchor(anchor, currentItems))
    }

    @Test
    fun preservesOffsetWhenDateHeadersChangeLazyColumnIndices() {
        val anchor = MessageScrollAnchor("message-20", 18)
        val currentItems = listOf(
            MessageAnchorTarget("message-10", 2),
            MessageAnchorTarget("message-20", 7)
        )

        assertEquals(7 to 18, resolveMessageScrollAnchor(anchor, currentItems))
    }

    @Test
    fun returnsNullWhenAnchorMessageWasRemovedOrNotFound() {
        val anchor = MessageScrollAnchor("deleted-message", 12)

        assertNull(
            resolveMessageScrollAnchor(
                anchor,
                listOf(MessageAnchorTarget("other-message", 0))
            )
        )
    }

    @Test
    fun rejectsBlankIdsAndNegativeLazyListIndices() {
        assertNull(
            resolveMessageScrollAnchor(
                MessageScrollAnchor("", 10),
                listOf(MessageAnchorTarget("message-1", 0))
            )
        )
        assertNull(
            resolveMessageScrollAnchor(
                MessageScrollAnchor("message-1", 10),
                listOf(MessageAnchorTarget("message-1", -1))
            )
        )
    }

    @Test
    fun preservesSignedScrollToItemOffset() {
        assertEquals(
            2 to -5,
            resolveMessageScrollAnchor(
                MessageScrollAnchor("message-2", -5),
                listOf(MessageAnchorTarget("message-2", 2))
            )
        )
    }

    @Test
    fun mapsMessageIdsToLazyIndicesIncludingDateHeaders() {
        assertEquals(
            listOf(
                MessageAnchorTarget("a", 1),
                MessageAnchorTarget("b", 2),
                MessageAnchorTarget("c", 4)
            ),
            buildMessageAnchorTargets(listOf(listOf("a", "b"), listOf("c")))
        )
    }

    @Test
    fun ignoresEmptyGroupsAndBlankMessageIds() {
        assertEquals(
            listOf(MessageAnchorTarget("a", 2)),
            buildMessageAnchorTargets(listOf(emptyList(), listOf("", "a")))
        )
    }

    @Test
    fun countsRowsWithBlankIdsToKeepLaterIndicesAligned() {
        assertEquals(
            listOf(
                MessageAnchorTarget("a", 1),
                MessageAnchorTarget("b", 4)
            ),
            buildMessageAnchorTargets(listOf(listOf("a", ""), listOf("b")))
        )
    }

    @Test
    fun capturesFirstVisibleMessageAndSkipsDateHeaderKeys() {
        val anchor = captureVisibleMessageAnchor(
            listOf(
                VisibleMessageRow("date-2026-12-15", 0),
                VisibleMessageRow("message-125", -24),
                VisibleMessageRow("message-126", 36)
            ),
            listOf(
                MessageAnchorTarget("message-125", 1),
                MessageAnchorTarget("message-126", 2)
            )
        )
        assertEquals(MessageScrollAnchor("message-125", 24), anchor)
    }

    @Test
    fun returnsNullWhenNoVisibleMessageMatchesCurrentTargets() {
        assertNull(
            captureVisibleMessageAnchor(
                listOf(VisibleMessageRow("date-2026-12-15", 0)),
                emptyList()
            )
        )
    }
}
