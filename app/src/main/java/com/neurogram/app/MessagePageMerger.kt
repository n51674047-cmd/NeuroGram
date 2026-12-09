package com.neurogram.app

/**
 * Merges a fetched page/live snapshot into the currently displayed messages.
 *
 * The caller owns conflict authority: [preferIncoming] must return true only
 * when the incoming representation is at least as authoritative/fresh as the
 * currently stored representation. This prevents a history page that completed
 * late from regressing a newer live-listener update.
 *
 * Existing pending records absent from the incoming result are retained.
 */
internal fun <T> mergeMessagePage(
    existing: List<T>,
    incoming: List<T>,
    idOf: (T) -> String,
    isPending: (T) -> Boolean,
    chronologicalComparator: Comparator<T>,
    preferIncoming: (current: T, candidate: T) -> Boolean = { _, _ -> true }
): List<T> {
    val mergedById = LinkedHashMap<String, T>(existing.size + incoming.size)

    existing.forEach { item ->
        val id = idOf(item)
        if (id.isNotBlank()) mergedById[id] = item
    }

    incoming.forEach { item ->
        val id = idOf(item)
        if (id.isNotBlank()) {
            val current = mergedById[id]
            if (current == null || preferIncoming(current, item)) {
                mergedById[id] = item
            }
        }
    }

    val incomingIds = incoming.asSequence()
        .map(idOf)
        .filter(String::isNotBlank)
        .toSet()

    existing.forEach { item ->
        val id = idOf(item)
        if (id.isNotBlank() && id !in incomingIds && isPending(item)) {
            mergedById[id] = item
        }
    }

    return mergedById.values.sortedWith(chronologicalComparator)
}
