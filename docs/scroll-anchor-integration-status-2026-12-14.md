# Scroll-anchor integration status (2026-12-14)

## Verified on main

- `MessageScrollAnchor.kt` contains pure helpers to resolve a message-ID anchor and map grouped date/message rows to LazyColumn indices.
- `MessageScrollAnchorTest.kt` contains seven unit tests, including date-header index mapping and empty/blank group handling.
- Commit `4ccabef1c6ca12220f46454413460e5c2f37de28` adds grouped-message index mapping.
- Commit `07c5e2b5e00b97145328c1fd2ad4ffd4b208be67` adds tests for that mapping.
- GitHub Actions run 241 for head `07c5e2b5e00b97145328c1fd2ad4ffd4b208be67` completed successfully. Its build job ran Android unit tests, built the debug APK, uploaded artifact `NeuroGram-debug`, and published the update release.

## Remaining integration gap

The current `ChatScreen` in `MainActivity.kt` still attaches an unbounded listener:

```kotlin
chatRef.collection("messages").orderBy("createdAt")
    .addSnapshotListener(...)
```

The scroll-anchor helpers are currently standalone pure functions. The current ChatScreen excerpt does not call `buildMessageAnchorTargets` or `resolveMessageScrollAnchor`, and it still maps the complete listener snapshot directly into `messages`.

Therefore:
- do not describe scroll anchoring as integrated into the live chat yet;
- do not describe history pagination as active;
- do not bump the app version based on these helper commits alone.

## Safe next implementation sequence

1. Extract the current Firestore document-to-MessageItem mapping into a shared mapper without changing receipt writes.
2. Introduce a state holder for loaded pages and live updates, keyed by Firestore document ID.
3. Fetch the newest 50 documents and retain the last DocumentSnapshot as the older-page cursor.
4. Keep notification/delivery listeners independent.
5. Before prepending an older page, capture the first visible message ID and pixel offset; after merging, rebuild grouped lazy-list targets and restore the anchor.
6. Supply an explicit freshness rule based on authoritative edit/update metadata; do not use arrival order or creation time as an edit version.
7. Test page boundaries, missing timestamps, pending local writes, live arrivals during paging, edits racing with page fetches, and quoted-message lookup outside the loaded window.
8. Verify on two devices and require a successful Actions run before publishing a new app version.

This document records repository state only. It makes no Firestore writes and changes no application behavior.
