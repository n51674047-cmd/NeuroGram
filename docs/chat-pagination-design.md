# Chat history pagination: implementation plan

Audit date: 2026-12-03

## Verified current behavior

In `app/src/main/java/com/neurogram/app/MainActivity.kt`:

- `ChatScreen` currently listens to `chats/{chatId}/messages.orderBy("createdAt")` without a limit and replaces the in-memory `messages` list from the complete snapshot.
- A separate listener watches the newest 100 messages in descending order for incoming notifications and delivery receipts.
- The active-chat listener tracks newly observed incoming document IDs, resets unread state, and writes read receipts. These side effects must not be moved into a historical-page fetch.
- Reply navigation and pinned-message navigation currently search only the in-memory list.
- The UI model falls back from `createdAt` to `clientCreatedAt`, but the Firestore query orders only by `createdAt`. Documents without `createdAt` are not included by that query, so timestamp migration/fallback behavior must be addressed before relying on page boundaries.

## Safe target architecture

1. Introduce a repository for message reads; keep Firestore writes and receipt policy in their existing owner until separately tested.
2. Initial history query: descending by `createdAt`, limit 50; reverse the returned page for chronological rendering.
3. Keep a bounded live listener for the newest 50 documents. Merge live results and historical pages by document ID.
4. Use the oldest loaded document snapshot as the cursor with `startAfter(lastDocument)`; fetch older pages in descending order, reverse each page, and prepend.
5. Preserve documents with pending local writes when merging server pages. Do not overwrite a pending version with a stale server copy.
6. Maintain a per-chat loading lock and `hasMore`; update the cursor only from the last document in the fetched descending page.
7. Do not mark historical messages delivered/read merely because an older page was fetched. Receipt writes must remain scoped to genuinely new incoming events or the active visible chat policy.
8. Update Reply and pinned-message navigation to fetch successive pages until the target is found or the server returns an empty/short page. A missing target after exhausting pages can then be reported as deleted/unavailable.
9. Keep date headers derived from the merged chronological list; use stable document IDs as LazyColumn keys.

## Timestamp and ordering prerequisite

Before rollout, inspect existing message documents for missing `createdAt` values and confirm all new message writes set a server timestamp plus a client fallback. A query ordered by `createdAt` cannot page documents that do not contain that field. If legacy records need migration, do it as a separate controlled backfill; do not silently switch to a composite query without emulator tests and index verification.

## Required tests before enabling pagination

- Exactly 50, 51, and 100+ documents across page boundaries.
- Equal timestamps and deterministic document ordering.
- Duplicate documents returned by both live listener and page query.
- Pending local write survives merge with an older server page.
- New live message arrives while an older-page request is in flight.
- Empty/short final page and repeated scroll events.
- Reply and pinned target in a page older than the initial 50.
- Deleted target after all pages exhausted.
- Receipt counters and `readAt`/`deliveredAt` are not rewritten by page fetches.
- Firestore emulator membership access and Android compilation.

## Rollout sequence

Implement and test the pure page-merge/cursor layer first; integrate the repository second; change Compose scroll loading and deep-link navigation third. Do not add `.limit(50)` to the current listener as a standalone change.

## Follow-up audit: current sender and scroll state

Audit date: 2026-12-08

- The current message sender writes both `createdAt: FieldValue.serverTimestamp()` and `clientCreatedAt: Timestamp.now()` in the same message document. This is the correct dual-timestamp pattern for new messages.
- The active chat listener still uses an unbounded ascending `orderBy("createdAt")` query and replaces the complete in-memory list. Pagination must not be enabled until that listener is split into a bounded live window plus independent historical reads.
- The chat UI already uses `rememberLazyListState()`, stable message document IDs as item keys, and date sticky headers. Because the list contains one header per date group, a saved raw LazyColumn index is not a stable anchor when older days are prepended. Preserve the first visible message document ID and its pixel offset, then resolve its new lazy index after the merge; date-header indices must be recalculated from the grouped data.
- Pinned-message navigation and Reply currently search only the loaded `messages` list. They must call the repository's fetch-by-id / older-page path before showing an unavailable message.

## Remaining external verification blocker

The source code confirms that new message writes include both timestamps, but repository access cannot inspect the live Firestore dataset. Before rollout, an owner with Firebase access must run a read-only count/query for message documents missing `createdAt` and report whether legacy records require backfill. Do not claim that the collection is clean based only on the Kotlin write path.


## Follow-up merge-contract review

Audit date: 2026-12-09

The current pure helper `mergeMessagePage` is deterministic for the tested cases, but its conflict policy is intentionally simple: for an ID present in both lists, the incoming record wins; an existing pending record is retained only when that ID is absent from the incoming page. This means callers must not pass an older/stale representation as the incoming value for an ID that is also locally pending. Before connecting live snapshots and history pages concurrently, define a freshness/authority rule for same-ID conflicts (for example, distinguish a confirmed acknowledgement from a cache/history copy) and test all three cases: pending + confirmed acknowledgement, pending + stale non-pending copy, and confirmed + newer live update. Do not infer freshness from list order or timestamps that can be null/server-pending.

The current six unit tests cover ordering, blank IDs, empty pages, duplicate IDs, and basic pending/confirmed replacement. They do not yet cover the concurrent arrival of a live update while a history request is in flight, nor prove that an older page cannot regress a newer live representation. Keep repository integration blocked until those conflict tests and the cursor/anchor behavior are implemented.
