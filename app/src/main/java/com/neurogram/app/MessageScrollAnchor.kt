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
