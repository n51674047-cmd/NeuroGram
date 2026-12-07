# NeuroGram chat pagination audit

Audit date: 2026-12-07
Branch: `main`
Audited head: `f5400bf402127003ab70f916e0dbf910c8274f1a`

## Confirmed repository state

- The repository is public and the default branch is `main`.
- `MessagePageMerger.kt` is a pure, Firebase-independent merge helper.
- `MessagePageMergerTest.kt` contains the merge edge-case tests added before this audit.
- `build-apk.yml` runs `gradle testDebugUnitTest` before `gradle assembleDebug`.
- The last observed Android workflow run for the current head is run 230 and completed successfully.

## Important distinction between the two message listeners

The current `MainActivity.kt` contains two separate listeners with different responsibilities:

1. The chat-list notification/delivery listener watches each active chat's newest 100 messages in descending `createdAt` order. It emits notifications for newly added incoming messages and updates `deliveredAt` for undelivered incoming documents.
2. The open `ChatScreen` listener watches `chats/{chatId}/messages.orderBy("createdAt")` with no limit and maps the complete result into the chronological UI list. It also participates in the active-chat read-receipt flow.

Do not replace either listener with a simple `.limit(50)`. Doing so could silently remove delivery/notification coverage or make the visible chat forget older history.

## Safe next implementation boundary

The next code change should introduce a read-only history page source for the open chat:

- Query the newest 50 documents ordered by `createdAt DESC`.
- Retain each page's final/oldest `DocumentSnapshot` as the Firestore cursor.
- Fetch older pages with `startAfter(cursor)` and the same descending order.
- Reverse each fetched page before chronological rendering.
- Merge page results with live updates by document ID through `mergeMessagePage`.
- Keep the notification/delivery listener independent until its behavior has dedicated tests.
- Keep receipt writes out of historical-page fetch callbacks.
- Use one in-flight request guard per chat and stop when an empty/short page proves there is no more history.

## Blocking compatibility question: legacy timestamps

The chat UI currently displays `createdAt` with a fallback to `clientCreatedAt`, while the Firestore query orders only by `createdAt`. Firestore ordered queries exclude documents that do not contain the ordered field. Before enabling pagination, inspect existing message records or provide a controlled migration for missing `createdAt`; a client-side fallback alone does not make those records appear in the query.

Do not add a speculative composite order or backfill in the Android client. Verify the actual schema and Firestore rules first.

## Required verification before rollout

- Unit tests for page boundaries, duplicate live/page records, pending local writes, and deterministic ordering for equal timestamps.
- Firestore emulator/integration coverage for cursor pagination and membership rules.
- A test where a new live message arrives while an older-page request is in flight.
- Reply/pinned-message navigation to targets older than the first page.
- Confirmation that historical fetches do not write `deliveredAt`, `readAt`, unread counters, or notifications.
- Successful Android unit tests and APK build on GitHub Actions.

This audit intentionally changes no runtime behavior. It records the verified integration boundary so the next implementation does not break the existing notification and receipt paths.
