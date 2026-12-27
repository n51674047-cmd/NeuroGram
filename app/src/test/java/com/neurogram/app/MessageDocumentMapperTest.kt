package com.neurogram.app

import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class MessageDocumentMapperTest {
    private val serverTime = Timestamp(Date(1_700_000_000_000L))
    private val clientTime = Timestamp(Date(1_699_999_000_000L))

    @Test
    fun mapsCoreFieldsAndDeliveryReceipts() {
        val message = mapMessageData(
            id = "message-1",
            data = mapOf(
                "senderId" to "user-1",
                "senderName" to "Alex",
                "text" to "Hello",
                "createdAt" to serverTime,
                "deliveredAt" to serverTime,
                "readAt" to serverTime,
                "edited" to true
            ),
            hasPendingWrites = false
        )

        assertEquals("message-1", message.id)
        assertEquals("user-1", message.senderId)
        assertEquals("Alex", message.senderName)
        assertEquals("Hello", message.text)
        assertEquals(serverTime, message.createdAt)
        assertTrue(message.delivered)
        assertTrue(message.read)
        assertTrue(message.edited)
        assertFalse(message.pending)
    }

    @Test
    fun usesClientTimestampWhenServerTimestampIsMissing() {
        val message = mapMessageData(
            "local-message",
            mapOf("clientCreatedAt" to clientTime),
            hasPendingWrites = true
        )

        assertEquals(clientTime, message.createdAt)
        assertTrue(message.pending)
    }

    @Test
    fun serverTimestampTakesPrecedenceOverClientTimestamp() {
        val message = mapMessageData(
            "message-2",
            mapOf(
                "createdAt" to serverTime,
                "clientCreatedAt" to clientTime
            ),
            hasPendingWrites = false
        )

        assertEquals(serverTime, message.createdAt)
    }

    @Test
    fun mapsMediaReplyForwardingAndDuration() {
        val message = mapMessageData(
            "media-1",
            mapOf(
                "mediaUrl" to "https://example.test/media.jpg",
                "mediaType" to "image",
                "mediaDurationMs" to 12_500L,
                "replyToId" to "original-1",
                "replyToText" to "Original text",
                "forwardedFrom" to "user-2"
            ),
            hasPendingWrites = false
        )

        assertEquals("https://example.test/media.jpg", message.mediaUrl)
        assertEquals("image", message.mediaType)
        assertEquals(12_500L, message.mediaDurationMs)
        assertEquals("original-1", message.replyToId)
        assertEquals("Original text", message.replyToText)
        assertEquals("user-2", message.forwardedFrom)
    }

    @Test
    fun normalizesReactionKeysAndUserIdsToStrings() {
        val message = mapMessageData(
            "reaction-1",
            mapOf(
                "reactions" to mapOf(
                    "👍" to listOf("user-1", null, 42),
                    7 to listOf("user-2"),
                    "empty" to "not-a-list"
                )
            ),
            hasPendingWrites = false
        )

        assertEquals(listOf("user-1", "42"), message.reactions["👍"])
        assertEquals(listOf("user-2"), message.reactions["7"])
        assertEquals(emptyList<String>(), message.reactions["empty"])
    }

    @Test
    fun suppliesSafeDefaultsForMissingOrWronglyTypedFields() {
        val message = mapMessageData(
            "minimal",
            mapOf("senderName" to 123, "text" to false, "mediaDurationMs" to "bad"),
            hasPendingWrites = false
        )

        assertEquals("Пользователь", message.senderName)
        assertEquals("", message.senderId)
        assertEquals("", message.text)
        assertNull(message.createdAt)
        assertEquals(0L, message.mediaDurationMs)
        assertFalse(message.delivered)
        assertFalse(message.read)
        assertFalse(message.edited)
        assertTrue(message.reactions.isEmpty())
    }
}
