package com.neurogram.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageHistoryPageTest {
    @Test
    fun fullPageUsesLastVisibleItemAsCursorAndReportsMore() {
        val fetched = (1..51).toList()

        val page = buildMessageHistoryPage(fetched, pageSize = 50)

        assertEquals((1..50).toList(), page.documents)
        assertEquals(50, page.nextCursor)
        assertTrue(page.hasMore)
    }

    @Test
    fun exactPageDoesNotReportMore() {
        val fetched = (1..50).toList()

        val page = buildMessageHistoryPage(fetched, pageSize = 50)

        assertEquals(fetched, page.documents)
        assertEquals(50, page.nextCursor)
        assertFalse(page.hasMore)
    }

    @Test
    fun shortPageDoesNotReportMore() {
        val page = buildMessageHistoryPage(listOf("a", "b", "c"), pageSize = 50)

        assertEquals(listOf("a", "b", "c"), page.documents)
        assertEquals("c", page.nextCursor)
        assertFalse(page.hasMore)
    }

    @Test
    fun emptyPageHasNoCursorAndNoMoreResults() {
        val page = buildMessageHistoryPage(emptyList<String>(), pageSize = 50)

        assertTrue(page.documents.isEmpty())
        assertNull(page.nextCursor)
        assertFalse(page.hasMore)
    }

    @Test
    fun lookAheadItemIsNeverReturnedOrUsedAsCursor() {
        val page = buildMessageHistoryPage(listOf("new", "middle", "old", "older"), pageSize = 3)

        assertEquals(listOf("new", "middle", "old"), page.documents)
        assertEquals("old", page.nextCursor)
        assertTrue(page.hasMore)
    }

    @Test
    fun chronologicalDocumentsReversesOnlyDisplayOrderAndKeepsCursor() {
        val page = buildMessageHistoryPage(
            fetched = listOf("newest", "middle", "oldest", "look-ahead"),
            pageSize = 3
        )

        assertEquals(listOf("oldest", "middle", "newest"), page.chronologicalDocuments())
        assertEquals("oldest", page.nextCursor)
        assertTrue(page.hasMore)
    }

    @Test
    fun chronologicalDocumentsHandlesEmptyAndSingleItemPages() {
        val empty = buildMessageHistoryPage(emptyList<String>())
        val single = buildMessageHistoryPage(listOf("only"))

        assertTrue(empty.chronologicalDocuments().isEmpty())
        assertEquals(listOf("only"), single.chronologicalDocuments())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidPageSize() {
        buildMessageHistoryPage(listOf(1), pageSize = 0)
    }
}
