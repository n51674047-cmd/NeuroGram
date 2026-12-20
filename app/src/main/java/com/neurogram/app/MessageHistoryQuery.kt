package com.neurogram.app

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.Query

/**
 * Builds one page of older chat messages.
 *
 * Results are ordered newest-first so the last document is the cursor for the
 * next (older) page. Reverse each fetched page before merging it into the
 * chronological UI list.
 *
 * Documents without createdAt are intentionally not returned by this query;
 * run the timestamp audit/backfill before enabling this loader for legacy chats.
 */
internal const val MESSAGE_HISTORY_PAGE_SIZE = 50

internal fun buildOlderMessagePageQuery(
    messages: CollectionReference,
    oldestLoadedDocument: DocumentSnapshot? = null,
    pageSize: Int = MESSAGE_HISTORY_PAGE_SIZE
): Query {
    require(pageSize in 1..100) { "pageSize must be between 1 and 100" }

    var query = messages
        .orderBy("createdAt", Query.Direction.DESCENDING)
        .orderBy(FieldPath.documentId(), Query.Direction.DESCENDING)
        .limit(pageSize.toLong())

    if (oldestLoadedDocument != null) {
        query = query.startAfter(oldestLoadedDocument)
    }

    return query
}
