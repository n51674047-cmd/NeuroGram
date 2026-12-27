package com.neurogram.app

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.SnapshotMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito

class MessageDocumentMapperTest {
    @Test
    fun mapsCoreFieldsAndPendingWriteMetadata() {
        val document = Mockito.mock(DocumentSnapshot::class.java)
        val metadata = Mockito.mock(SnapshotMetadata::class.java)
        val createdAt = Timestamp(1_700_000_000L, 0)

        Mockito.`when`(document.id).thenReturn("message-1")
        Mockito.`when`(document.metadata).thenReturn(metadata)
        Mockito.`when`(metadata.hasPendingWrites()).thenReturn(true)
        Mockito.`when`(document.data).thenReturn(
            mapOf(
                "senderId" to "user-1",
                "senderName" to "Vadim",
                "text" to "Hello",
                "createdAt" to createdAt,
                "deliveredAt" to createdAt,
                "readAt" to null,
                "reactions" to mapOf("👍" to listOf("user-2")),
                "replyToId" to "parent-1",
                "mediaUrl" to "https://example.test/photo.jpg",
                "mediaType" to "image",
                "edited" to true,
                "forwardedFrom" to "Original sender",
                "mediaDurationMs" to 1200L
            )
        )

        val message = mapMessageDocument(document)

        assertEquals("message-1", message.id)
        assertEquals("user-1", message.senderId)
        assertEquals("Vadim", message.senderName)
        assertEquals("Hello", message.text)
        assertTrue(message.delivered)
        assertFalse(message.read)
        assertTrue(message.pending)
        assertEquals(createdAt, message.createdAt)
        assertEquals("parent-1", message.replyToId)
        assertEquals("https://example.test/photo.jpg", message.mediaUrl)
        assertEquals("image", message.mediaType)
        assertTrue(message.edited)
        assertEquals(listOf("user-2"), message.reactions["👍"])
        assertEquals("Original sender", message.forwardedFrom)
        assertEquals(1200L, message.mediaDurationMs)
    }

    @Test
    fun usesClientTimestampAndSafeDefaultsWhenOptionalFieldsAreMissing() {
        val document = Mockito.mock(DocumentSnapshot::class.java)
        val metadata = Mockito.mock(SnapshotMetadata::class.java)
        val clientCreatedAt = Timestamp(1_700_000_100L, 0)

        Mockito.`when`(document.id).thenReturn("local-message")
        Mockito.`when`(document.metadata).thenReturn(metadata)
        Mockito.`when`(metadata.hasPendingWrites()).thenReturn(false)
        Mockito.`when`(document.data).thenReturn(
            mapOf("clientCreatedAt" to clientCreatedAt)
        )

        val message = mapMessageDocument(document)

        assertEquals("Пользователь", message.senderName)
        assertEquals("", message.senderId)
        assertEquals("", message.text)
        assertFalse(message.pending)
        assertFalse(message.delivered)
        assertFalse(message.read)
        assertEquals(clientCreatedAt, message.createdAt)
        assertTrue(message.reactions.isEmpty())
        assertEquals("", message.mediaUrl)
        assertEquals("", message.mediaType)
        assertEquals(0L, message.mediaDurationMs)
    }
}
