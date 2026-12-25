# Pagination live-listener cutover audit

Date: 2026-12-25
Base revision: 8cf65ccedbe562d8e9b07f1375ad55fff1e2f335

## Current integration boundary

`ChatScreen` in `MainActivity.kt` still owns one unbounded listener:

```kotlin
chatRef.collection("messages").orderBy("createdAt")
    .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, messageException -> ... }
```

The callback does more than render messages. It also:
- maps Firestore documents to `MessageItem`;
- detects newly incoming message IDs;
- resets unread counters and updates `lastReadAt`;
- writes delivery/read receipts for incoming documents.

Therefore, replacing this listener with the bounded 50-document live window is not a render-only change. It would silently change receipt and unread behavior unless those responsibilities are explicitly preserved.

## Existing repository contract

- `ChatRepository.observeLatestMessages(chatId)` provides a bounded live window.
- `loadInitialPage(chatId)` and `loadOlderPage(chatId, cursor)` fetch one-shot history pages.
- A history query orders by `createdAt DESC`, then document ID DESC.
- `buildMessageHistoryPage` keeps the first 50 of up to 51 fetched documents; the cursor is the last visible document, never the look-ahead document.
- Reverse each descending page before merging into the chronological UI list.
- `ChatPageRequestGate` allows one older-page request per chat and permits different chats concurrently.

## Required cutover sequence

1. Extract the existing document-to-`MessageItem` mapping into one shared mapper; preserve `hasPendingWrites()` and the `createdAt ?: clientCreatedAt` display fallback.
2. Keep the existing listener behavior until the replacement is complete.
3. Introduce explicit UI state for initial loading, next-page loading, `hasMore`, cursor, and page error.
4. Subscribe to the bounded live window and load the initial history page. Merge by document ID; live snapshots must win over older history representations for the same ID.
5. Preserve unread reset and receipt writes deliberately. Do not assume a 50-message snapshot covers every unread incoming message. Decide whether to use a separate unread/receipt query or a server-side read-state operation before removing the old callback behavior.
6. Trigger older-page loading near the top of the list, with the per-chat request gate and a same-chat stale-result guard.
7. Before prepending a page, capture the first visible message key and pixel offset. After merge, resolve that key through `buildMessageAnchorTargets` and restore with `scrollToItem`.
8. Remove both chat and message listeners when the chat leaves composition. Ignore callbacks whose chat ID no longer matches the active screen.
9. Only after these behaviors are covered by tests should the unbounded listener be removed.

## Data compatibility gate

The current history query orders by `createdAt`. Firestore does not return documents missing that ordered field. The query file explicitly requires a timestamp audit/backfill before enabling pagination for legacy chats. Do not silently substitute `clientCreatedAt` in the query: it is a different field and does not provide a compatible cursor across mixed records.

## Acceptance checks

- Initial page contains at most 50 visible records and exposes the correct cursor/hasMore state.
- The 51st look-ahead record is not skipped by the next page.
- Live updates continue while older history is loading.
- A late history result cannot overwrite a newer live edit.
- Pending local writes remain visible.
- Opening a chat does not mark only the latest 50 messages read while leaving older unread messages inconsistent.
- A failed page can be retried with the same cursor.
- Switching chats cannot apply a previous chat's page result.
- Prepending history preserves the visible message and its pixel offset.
- Both listeners are removed on disposal.

## Verification status

This is an integration audit, not an implementation claim. The Compose cutover and the legacy timestamp audit remain outstanding.