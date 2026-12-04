package com.neurogram.app

/**
 * Merges a newly fetched page/live snapshot into the currently displayed messages.
 *
 * The list is kept in the same chronological order expected by the chat UI.
 * Incoming records replace cached records with the same ID, except that a locally
 * pending record is retained when the incoming result does not contain that ID.
 *
 * This helper is deliberately independent of Firebase and Compose so its behavior
 * can be unit-tested before it is wired into the chat listener.
 */
internal fun <T> mergeMessagePage(
    existing: List<T>,
    incoming: List<T>,
    idOf: (T) -> String,
    isPending: (T) -> Boolean,
    chronologicalComparator: Comparator<T>
): List<T> {
    val mergedById = LinkedHashMap<String, T>(existing.size + incoming.size)

    existing.forEach { item ->
        val id = idOf(item)
        if (id.isNotBlank()) mergedById[id] = item
    }

    incoming.forEach { item ->
        val id = idOf(item)
        if (id.isNotBlank()) {
            val previous = mergedById[id]
            // A confirmed/server copy supersedes a pending copy with the same ID.
            mergedById[id] = item
            if (previous != null && isPending(previous) && isPending(item)) {
                // Keep the newest pending representation supplied by the listener.
                mergedById[id] = item
            }
        }
    }

    val incomingIds = incoming.asSequence()
        .map(idOf)
        .filter(String::isNotBlank)
        .toSet()

    // A pending local write may not yet be present in a server page.
    existing.forEach { item ->
        val id = idOf(item)
        if (id.isNotBlank() && id !in incomingIds && isPending(item)) {
            mergedById[id] = item
        }
    }

    return mergedById.values.sortedWith(chronologicalComparator)
}
