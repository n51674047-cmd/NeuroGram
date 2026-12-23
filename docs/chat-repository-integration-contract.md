# ChatRepository integration contract

Status: repository-level contract; the Compose integration is not implemented by this document.

## Verified implementation

- `ChatRepository.observeLatestMessages()` attaches a Firestore snapshot listener to a descending query limited to `MESSAGE_HISTORY_PAGE_SIZE` (50).
- `loadInitialPage()` and `loadOlderPage()` fetch 51 documents, return at most 50, and use the last returned document as the next cursor.
- `MessageHistoryPage.hasMore` is based on whether the extra look-ahead document exists.
- `MessagePageMerger` deduplicates nonblank IDs and can retain pending local records.
- `MessageHistoryQuery` orders by `createdAt DESC` and document ID DESC. It excludes documents without `createdAt`.

## Required UI integration rules

1. Keep the live listener registration in a lifecycle-aware owner and remove it when the chat is left or the owner is disposed.
2. Treat listener snapshots and history pages as newest-first. Convert each incoming batch to the UI's chronological order before merging, or ensure the merge comparator produces that order.
3. Keep the listener window and history cursor separate. The listener is not the pagination cursor.
4. Deduplicate overlap between the live window and the initial page by document ID using `mergeMessagePage`.
5. Do not advance the history cursor on a failed request or an empty result. Set `hasMore = false` only after a successful page response with no look-ahead document.
6. Serialize older-page requests (one in flight per chat) to prevent two requests from using the same cursor.
7. Capture the visible message ID and signed pixel offset immediately before prepending a successful older page. Restore only after the new list data has been applied; do not restore for ordinary live updates.
8. Keep local pending messages when applying both listener snapshots and history pages. Define `preferIncoming` so a late history result cannot overwrite a newer live representation.

## Compatibility gate before enabling pagination

The query requires `createdAt`. Documents without that field are not returned by Firestore ordered queries. Run the existing timestamp audit and perform any approved backfill before switching existing chats to this loader. Do not silently substitute `clientCreatedAt` in the query: that would change cursor semantics and may split the history.

## Validation still required

- Add repository tests for page slicing, look-ahead, cursor selection, and empty-page behavior.
- Integrate the repository into `MainActivity.kt` without leaving the old unbounded listener active.
- Run Android unit tests and the debug APK workflow on the resulting commit.
- Verify with a test chat containing more than 50 messages, equal timestamps, a pending local message, and a document missing `createdAt`.

No Firebase data was modified as part of this contract.
