package com.neurogram.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPageRequestGateTest {
    @Test
    fun blocksSecondOlderPageRequestForSameChat() {
        val gate = ChatPageRequestGate()

        assertTrue(gate.tryAcquire("chat-1"))
        assertFalse(gate.tryAcquire("chat-1"))
    }

    @Test
    fun allowsRequestsForDifferentChatsConcurrently() {
        val gate = ChatPageRequestGate()

        assertTrue(gate.tryAcquire("chat-1"))
        assertTrue(gate.tryAcquire("chat-2"))
    }

    @Test
    fun releasingRequestAllowsRetryForSameChat() {
        val gate = ChatPageRequestGate()

        assertTrue(gate.tryAcquire("chat-1"))
        gate.release("chat-1")

        assertTrue(gate.tryAcquire("chat-1"))
    }

    @Test
    fun releasingOneChatDoesNotUnlockAnotherChat() {
        val gate = ChatPageRequestGate()

        assertTrue(gate.tryAcquire("chat-1"))
        assertTrue(gate.tryAcquire("chat-2"))
        gate.release("chat-1")

        assertTrue(gate.tryAcquire("chat-1"))
        assertFalse(gate.tryAcquire("chat-2"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankChatId() {
        ChatPageRequestGate().tryAcquire(" ")
    }
}
