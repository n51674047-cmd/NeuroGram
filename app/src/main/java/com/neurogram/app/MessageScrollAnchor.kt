package com.neurogram.app

/**
 * Stable scroll position for a message while older rows are prepended.
 *
 * [scrollOffsetPx] is the LazyListState first-visible-item offset captured
 * before the list changes. The caller must capture a message row (not a date
 * header) and resolve its current LazyColumn index after the merge.
 */
internal data class MessageScrollAnchor(
    val messageId: String,
    val scrollOffsetPx: Int
)

/** Maps a message ID to its current LazyColumn item index. */
internal data class MessageAnchorTarget(
    val messageId: String,
    val lazyListIndex: Int
)

/**
 * Returns the new LazyColumn index and the original pixel offset.
 *
 * A null result means the anchor message is no longer present; the UI should
 * then use an explicit fallback rather than silently restoring an old index.
 */
internal fun resolveMessageScrollAnchor(
    anchor: MessageScrollAnchor,
    currentItems: List<MessageAnchorTarget>
): Pair<Int, Int>? {
    if (anchor.messageId.isBlank()) return null

    val target = currentItems.firstOrNull {
        it.messageId == anchor.messageId && it.lazyListIndex >= 0
    } ?: return null

    return target.lazyListIndex to anchor.scrollOffsetPx.coerceAtLeast(0)
}

/**
 * Builds LazyColumn indices for grouped message rows. Each non-empty date group
 * contributes one sticky-header item before its message rows.
 */
internal fun buildMessageAnchorTargets(
    groupedMessageIds: List<List<String>>
): List<MessageAnchorTarget> {
    val targets = ArrayList<MessageAnchorTarget>()
    var lazyIndex = 0
    groupedMessageIds.forEach { group ->
        if (group.isNotEmpty()) {
            lazyIndex++ // sticky date header
            group.forEach { id ->
                if (id.isNotBlank()) {
                    targets += MessageAnchorTarget(id, lazyIndex)
                }
                // LazyColumn still emits a row for blank IDs; count it so
                // subsequent indices remain aligned with the actual list.
                lazyIndex++
            }
        }
    }
    return targets
}

/** A visible LazyColumn row represented by its stable key and pixel offset. */
internal data class VisibleMessageRow(
    val key: String,
    val offsetPx: Int
)

/**
 * Captures the first visible message row, skipping date-header keys and rows
 * that are not present in the current message target map.
 */
internal fun captureVisibleMessageAnchor(
    visibleRows: List<VisibleMessageRow>,
    currentItems: List<MessageAnchorTarget>
): MessageScrollAnchor? {
    val messageIds = currentItems.asSequence().map { it.messageId }.toHashSet()
    val row = visibleRows.firstOrNull {
        it.key.isNotBlank() && it.key in messageIds
    } ?: return null
    return MessageScrollAnchor(row.key, row.offsetPx.coerceAtLeast(0))
}
