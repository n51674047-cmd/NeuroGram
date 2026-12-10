package com.neurogram.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MessagePageMergerTest {
    private data class Message(val id: String, val order: Int, val pending: Boolean = false, val body: String = "")

    private val byOrder = compareBy<Message> { it.order }.thenBy { it.id }

    private fun merge(existing: List<Message>, incoming: List<Message>) =
        mergeMessagePage(existing, incoming, Message::id, Message::pending, byOrder)

    @Test
    fun mergesPagesInChronologicalOrderAndRemovesDuplicateIds() {
        val result = merge(
            listOf(Message("b", 2), Message("a", 1)),
            listOf(Message("b", 2, body = "server"), Message("c", 3))
        )
        assertEquals(listOf("a", "b", "c"), result.map { it.id })
        assertEquals("server", result[1].body)
    }

    @Test
    fun keepsPendingLocalMessageMissingFromFetchedPage() {
        val pending = Message("local-1", 4, pending = true)
        val result = merge(listOf(Message("old", 1), pending), listOf(Message("old", 1)))
        assertEquals(listOf("old", "local-1"), result.map { it.id })
        assertEquals(true, result.last().pending)
    }

    @Test
    fun confirmedIncomingCopyReplacesPendingCopyWithSameId() {
        val result = merge(
            listOf(Message("same", 5, pending = true, body = "local")),
            listOf(Message("same", 5, pending = false, body = "confirmed"))
        )
        assertEquals(1, result.size)
        assertEquals(false, result.single().pending)
        assertEquals("confirmed", result.single().body)
    }

    @Test
    fun ignoresBlankIdsAndUsesStableIdTieBreakForEqualTimestamps() {
        val result = merge(
            listOf(Message("", 0), Message("z", 7), Message("a", 7)),
            listOf(Message("m", 7))
        )
        assertEquals(listOf("a", "m", "z"), result.map { it.id })
    }

    @Test
    fun emptyIncomingPagePreservesExistingMessages() {
        val existing = listOf(Message("a", 1), Message("b", 2))
        assertEquals(existing, merge(existing, emptyList()))
    }

    @Test
    fun staleHistoryPageCannotReplaceNewerLiveRepresentation() {
        val live = Message("same", 8, body = "new live text")
        val staleHistory = Message("same", 5, body = "old history text")
        val result = mergeMessagePage(
            existing = listOf(live),
            incoming = listOf(staleHistory),
            idOf = Message::id,
            isPending = Message::pending,
            chronologicalComparator = byOrder,
            preferIncoming = { current, candidate -> candidate.order >= current.order }
        )
        assertEquals("new live text", result.single().body)
        assertEquals(8, result.single().order)
    }

    @Test
    fun newerLiveRepresentationCanReplaceOlderConfirmedMessage() {
        val old = Message("same", 5, body = "before edit")
        val newer = Message("same", 6, body = "after edit")
        val result = mergeMessagePage(
            existing = listOf(old),
            incoming = listOf(newer),
            idOf = Message::id,
            isPending = Message::pending,
            chronologicalComparator = byOrder,
            preferIncoming = { current, candidate -> candidate.order >= current.order }
        )
        assertEquals("after edit", result.single().body)
    }

    @Test
    fun lastIncomingCopyWinsWhenPageContainsRepeatedId() {
        val result = merge(
            existing = emptyList(),
            incoming = listOf(
                Message("same", 5, body = "older snapshot"),
                Message("same", 5, body = "newer snapshot")
            )
        )

        assertEquals(1, result.size)
        assertEquals("newer snapshot", result.single().body)
    }

    @Test
    fun staleNonPendingHistoryCopyCannotReplacePendingLocalMessage() {
        val pending = Message("same", 8, pending = true, body = "local latest")
        val staleServerCopy = Message("same", 5, pending = false, body = "stale server copy")
        val result = mergeMessagePage(
            existing = listOf(pending),
            incoming = listOf(staleServerCopy),
            idOf = Message::id,
            isPending = Message::pending,
            chronologicalComparator = byOrder,
            preferIncoming = { current, candidate ->
                candidate.order >= current.order
            }
        )

        assertEquals(1, result.size)
        assertEquals(true, result.single().pending)
        assertEquals("local latest", result.single().body)
        assertEquals(8, result.single().order)
    }

    @Test
    fun rejectedStaleDuplicateDoesNotBlockLaterFreshDuplicate() {
        val current = Message("same", 8, body = "live latest")
        val stale = Message("same", 5, body = "old history")
        val fresh = Message("same", 9, body = "new live update")
        val result = mergeMessagePage(
            existing = listOf(current),
            incoming = listOf(stale, fresh),
            idOf = Message::id,
            isPending = Message::pending,
            chronologicalComparator = byOrder,
            preferIncoming = { existing, candidate ->
                candidate.order >= existing.order
            }
        )

        assertEquals(1, result.size)
        assertEquals("new live update", result.single().body)
        assertEquals(9, result.single().order)
    }

}
