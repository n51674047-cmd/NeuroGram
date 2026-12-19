# Compose integration plan for message scroll anchors

Status: implementation contract; no runtime behavior is changed by this document.

## Verified current structure

In `app/src/main/java/com/neurogram/app/MainActivity.kt`:

- Chat UI creates `listState` with `rememberLazyListState()`.
- Message history is currently observed by an unbounded
  `chatRef.collection("messages").orderBy("createdAt").addSnapshotListener(...)`.
- Messages are grouped by a yyyy-MM-dd date key.
- Each non-empty date group emits one `stickyHeader(key = "date-$dateKey")`
  followed by `items(dayMessages, key = { it.id })`.
- A `LaunchedEffect(messages.size)` follows the newest message only when the
  last visible LazyColumn item is already near the end.
- The current implementation does not prepend a separate history page.

## Safe integration contract

Do not restore an anchor on every listener update. Restore only after a
successful older-page prepend, otherwise incoming live messages and normal
user scrolling can be interrupted.

1. Immediately before a history request, read
   `listState.layoutInfo.visibleItemsInfo` in list-index order.
2. Build the target map from the exact same grouped rows used by the
   LazyColumn: one header for each non-empty group, then every message row.
   Keep the same ordering and include every rendered row in index counting.
3. Convert visible item keys to strings and pass message rows (not
   `date-...` header keys) to `captureVisibleMessageAnchor`. Preserve the
   signed offset contract already tested by `MessageScrollAnchorTest`.
4. Fetch the older page and merge it with existing messages by stable message
   ID. Do not update the anchor on a live-listener event.
5. After Compose has committed the new list, rebuild the target map from the
   new grouped list, call `resolveMessageScrollAnchor`, then invoke
   `listState.scrollToItem(index, offset)` in a coroutine.
6. If the anchor no longer exists, use a deliberate fallback (for example,
   preserve the prior first-visible index clamped to the new item count) and
   cover that fallback with a test. Never use a stale index without checking.
7. Keep the existing near-bottom auto-follow behavior for live messages, but
   make a history prepend an explicit event so it cannot be mistaken for a
   new-message arrival.

## Important prerequisites before pagination

- Audit Firestore timestamp coverage before relying on
  `orderBy("createdAt")` for historical pages; documents missing that field
  are excluded from ordered queries.
- Define deterministic ordering for equal timestamps (prefer a stable
  secondary field or document ID strategy).
- Confirm how pending local messages without server timestamps participate in
  ordering and page cursors.
- Keep the live listener bounded separately from older-page reads, and remove
  listener registrations in the existing `DisposableEffect` cleanup.

## Validation checklist

- Unit-test target indices against the exact header + message row layout.
- Test signed offsets for partially clipped first-visible messages.
- Test prepend while scrolled away from the bottom.
- Test a simultaneous live message arrival during an older-page request.
- Test empty page, duplicate IDs, missing anchor, and pending messages.
- Run the Android unit-test task and Debug APK workflow before claiming the
  Compose integration is complete.

No Kotlin source, Firestore data, workflow, or APK is modified by this plan.
