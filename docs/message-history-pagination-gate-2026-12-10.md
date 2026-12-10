# Message history pagination: implementation gate (2026-12-10)

## Verified current state

- `ChatScreen` in `app/src/main/java/com/neurogram/app/MainActivity.kt` still attaches an unbounded live listener to `chats/{chatId}/messages` ordered by `createdAt` (around line 2514).
- The notification listener is separate and queries the latest 100 messages ordered descending by `createdAt` (around line 871). Do not replace it as part of history pagination.
- The UI model maps `createdAt` with a fallback to `clientCreatedAt` (around line 2525), but the Firestore query itself orders only by `createdAt`.
- New sends write both `createdAt: serverTimestamp()` and `clientCreatedAt: Timestamp.now()` (around line 2226); forwarding does the same (around line 3029).
- `MessagePageMerger.kt` exists and exposes an explicit `preferIncoming` policy. Its default is incoming-wins, so production callers must supply a freshness policy rather than relying on the default.
- `MessagePageMergerTest.kt` currently contains **10** test methods (not eight).

## Pagination blocker

Firestore `orderBy("createdAt")` does not return documents where `createdAt` is absent. The UI fallback to `clientCreatedAt` cannot recover documents excluded by the query. The read-only audit script at `functions/scripts/audit-message-timestamps.cjs` has been committed but has not been run against the production project, so the size of this legacy-data risk is unknown.

## Safe implementation sequence

1. Run the existing read-only timestamp audit with authorized Firebase Admin credentials; report aggregate counts only. Do not commit credentials.
2. If documents lack `createdAt`, prepare a reviewed, resumable backfill using `clientCreatedAt` only where it is a valid Firestore Timestamp. Do not invent timestamps. Preserve a dry-run mode and batch limits.
3. Add a history repository that fetches the latest 50 documents ordered by `createdAt` descending, then uses the last document snapshot with `startAfter(lastSnapshot)` for older pages. Reverse each page before presenting chronological UI order.
4. Keep the notification/delivery listener independent. Avoid two overlapping full-history listeners.
5. Merge page results with live updates by document ID. Supply a comparator based on authoritative edit/update metadata (for example `editedAt` when present), not arrival order or message creation time alone. Keep pending local writes.
6. Preserve scroll position using the first visible message ID plus its pixel offset when prepending a page.
7. Test missing timestamps, equal timestamps, edited-message races, pending writes, duplicate page boundaries, empty pages, and quoted-message lookup outside the loaded window.

## Release gate

Do not claim pagination is active or bump the app version until:
- the timestamp audit has been reviewed;
- Android unit tests pass on the integrated implementation;
- emulator/device tests cover initial load, upward paging, live arrival, edits, read/delivery state, and notification navigation;
- GitHub Actions builds and publishes the resulting APK.

This document is an implementation audit only. It makes no Firestore writes and does not change application behavior.
