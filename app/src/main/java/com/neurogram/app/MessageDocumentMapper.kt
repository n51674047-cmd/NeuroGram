package com.neurogram.app

import com.google.firebase.firestore.DocumentSnapshot

/**
 * Converts a Firestore message document using the same field rules for both
 * live snapshots and historical pages.
 *
 * Keep the pending-write flag and client timestamp fallback: the UI relies on
 * both while a locally-created message is waiting for server acknowledgement.
 */
internal fun mapMessageDocument(doc: DocumentSnapshot): MessageItem {
    val reactionsRaw = doc.get("reactions") as? Map<*, *> ?: emptyMap<Any, Any>()
    val reactions = reactionsRaw.mapNotNull { (key, value) ->
        val users = (value as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        key?.toString()?.let { it to users }
    }.toMap()

    return MessageItem(
        id = doc.id,
        senderId = doc.getString("senderId") ?: "",
        senderName = doc.getString("senderName") ?: "Пользователь",
        text = doc.getString("text") ?: "",
        delivered = doc.getTimestamp("deliveredAt") != null,
        read = doc.getTimestamp("readAt") != null,
        pending = doc.metadata.hasPendingWrites(),
        createdAt = doc.getTimestamp("createdAt") ?: doc.getTimestamp("clientCreatedAt"),
        replyToId = doc.getString("replyToId") ?: "",
        replyToText = doc.getString("replyToText") ?: "",
        mediaUrl = doc.getString("mediaUrl") ?: "",
        mediaType = doc.getString("mediaType") ?: "",
        edited = doc.getBoolean("edited") == true,
        reactions = reactions,
        forwardedFrom = doc.getString("forwardedFrom") ?: "",
        mediaDurationMs = doc.getLong("mediaDurationMs") ?: 0L
    )
}
