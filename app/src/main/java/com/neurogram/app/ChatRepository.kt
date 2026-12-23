package com.neurogram.app

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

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
    fun observeLatestMessages(
        chatId: String,
        onUpdate: (documents: List<DocumentSnapshot>?, error: Exception?) -> Unit
    ): ListenerRegistration {
        require(chatId.isNotBlank()) { "chatId must not be blank" }

        return buildOlderMessagePageQuery(
            firestore.collection("chats").document(chatId).collection("messages"),
            pageSize = MESSAGE_HISTORY_PAGE_SIZE
        ).addSnapshotListener { snapshot, error ->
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

    fun loadOlderPage(
        chatId: String,
        cursor: DocumentSnapshot,
        onResult: (page: MessageHistoryPage<DocumentSnapshot>?, error: Exception?) -> Unit
    ) = loadPage(chatId, cursor, onResult)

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
