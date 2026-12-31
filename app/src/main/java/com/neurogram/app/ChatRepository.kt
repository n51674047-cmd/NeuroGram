package com.neurogram.app

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges

/**
 * Allows at most one older-page request per chat at a time.
 * Synchronized because Firestore callbacks may arrive on different threads.
 */
internal class ChatPageRequestGate {
    private val inFlightChatIds = mutableSetOf<String>()

    @Synchronized
    fun tryAcquire(chatId: String): Boolean {
        require(chatId.isNotBlank()) { "chatId must not be blank" }
        return inFlightChatIds.add(chatId)
    }

    @Synchronized
    fun release(chatId: String) {
        inFlightChatIds.remove(chatId)
    }
}

/**
 * Separates the bounded live window from one-shot historical page requests.
 *
 * The UI remains responsible for mapping snapshots to MessageItem and merging
 * live/history records by document ID. A page cursor is the last document
 * actually returned to the UI, not the extra look-ahead document.
 */
internal data class MessageHistoryPage<T>(
    val documents: List<T>,
    val nextCursor: T?,
    val hasMore: Boolean
)

/**
 * Returns the fetched page in oldest-to-newest order for the chat UI.
 * The page cursor deliberately remains the last item in the original
 * newest-first Firestore result, so the next request continues with older data.
 */
internal fun <T> MessageHistoryPage<T>.chronologicalDocuments(): List<T> =
    documents.asReversed()

/**
 * Converts a query result containing up to [pageSize] + 1 documents into a
 * visible page. The look-ahead document is never exposed or used as a cursor.
 */
internal fun <T> buildMessageHistoryPage(
    fetched: List<T>,
    pageSize: Int = MESSAGE_HISTORY_PAGE_SIZE
): MessageHistoryPage<T> {
    require(pageSize in 1..100) { "pageSize must be between 1 and 100" }

    val visible = fetched.take(pageSize)
    return MessageHistoryPage(
        documents = visible,
        nextCursor = visible.lastOrNull(),
        hasMore = fetched.size > pageSize
    )
}

internal class ChatRepository(
    private val firestore: FirebaseFirestore
) {
    private val olderPageRequests = ChatPageRequestGate()

    fun observeLatestMessages(
        chatId: String,
        onUpdate: (documents: List<DocumentSnapshot>?, error: Exception?) -> Unit
    ): ListenerRegistration {
        require(chatId.isNotBlank()) { "chatId must not be blank" }

        return buildOlderMessagePageQuery(
            firestore.collection("chats").document(chatId).collection("messages"),
            pageSize = MESSAGE_HISTORY_PAGE_SIZE
        ).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                onUpdate(null, error)
            } else {
                onUpdate(snapshot?.documents.orEmpty(), null)
            }
        }
    }

    fun loadInitialPage(
        chatId: String,
        onResult: (page: MessageHistoryPage<DocumentSnapshot>?, error: Exception?) -> Unit
    ) = loadPage(chatId, null, onResult)

    /**
     * Starts an older-page request only when this chat has no request in flight.
     *
     * Returns false when another older-page request for [chatId] is already
     * running. The gate is released on both success and failure, so a failed
     * request can be retried with the same cursor.
     */
    fun loadOlderPage(
        chatId: String,
        cursor: DocumentSnapshot,
        onResult: (page: MessageHistoryPage<DocumentSnapshot>?, error: Exception?) -> Unit
    ): Boolean {
        require(chatId.isNotBlank()) { "chatId must not be blank" }
        if (!olderPageRequests.tryAcquire(chatId)) return false

        try {
            loadPage(chatId, cursor) { page, error ->
                olderPageRequests.release(chatId)
                onResult(page, error)
            }
        } catch (exception: Exception) {
            olderPageRequests.release(chatId)
            throw exception
        }
        return true
    }

    private fun loadPage(
        chatId: String,
        cursor: DocumentSnapshot?,
        onResult: (page: MessageHistoryPage<DocumentSnapshot>?, error: Exception?) -> Unit
    ) {
        require(chatId.isNotBlank()) { "chatId must not be blank" }

        // Read one extra document to determine hasMore without a separate count.
        buildOlderMessagePageQuery(
            firestore.collection("chats").document(chatId).collection("messages"),
            oldestLoadedDocument = cursor,
            pageSize = MESSAGE_HISTORY_PAGE_SIZE + 1
        ).get()
            .addOnSuccessListener { snapshot ->
                onResult(buildMessageHistoryPage(snapshot.documents), null)
            }
            .addOnFailureListener { error ->
                onResult(null, error)
            }
    }
}
