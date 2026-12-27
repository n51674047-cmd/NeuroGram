package com.neurogram.app

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.Timestamp

/**
 * Converts Firestore message data using the same rules for live snapshots
 * and historical pages. Kept pure so field mapping can be unit-tested.
 */
internal fun mapMessageData(
    id: String,
    data: Map<String, Any?>,
    hasPendingWrites: Boolean
): MessageItem {
    val reactionsRaw = data["reactions"] as? Map<*, *> ?: emptyMap<Any, Any>()
    val reactions = reactionsRaw.mapNotNull { (key, value) ->
        val users = (value as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        key?.toString()?.let { it to users }
    }.toMap()

    return MessageItem(
        id = id,
        senderId = data["senderId"] as? String ?: "",
        senderName = data["senderName"] as? String ?: "Пользователь",
        text = data["text"] as? String ?: "",
        delivered = data["deliveredAt"] is Timestamp,
        read = data["readAt"] is Timestamp,
        pending = hasPendingWrites,
        createdAt = data["createdAt"] as? Timestamp
            ?: data["clientCreatedAt"] as? Timestamp,
        replyToId = data["replyToId"] as? String ?: "",
        replyToText = data["replyToText"] as? String ?: "",
        mediaUrl = data["mediaUrl"] as? String ?: "",
        mediaType = data["mediaType"] as? String ?: "",
        edited = data["edited"] as? Boolean ?: false,
        reactions = reactions,
        forwardedFrom = data["forwardedFrom"] as? String ?: "",
        mediaDurationMs = data["mediaDurationMs"] as? Long ?: 0L
    )
}

/** Snapshot adapter; all field interpretation lives in [mapMessageData]. */
internal fun mapMessageDocument(doc: DocumentSnapshot): MessageItem =
    mapMessageData(
        id = doc.id,
        data = doc.data.orEmpty(),
        hasPendingWrites = doc.metadata.hasPendingWrites()
    )
