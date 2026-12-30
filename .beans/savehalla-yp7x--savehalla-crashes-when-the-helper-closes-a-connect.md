---
# savehalla-yp7x
title: SaveHalla crashes when the helper closes a connection during a call
status: completed
type: bug
priority: high
created_at: 2026-12-30T17:41:50Z
updated_at: 2026-12-30T19:20:43Z
parent: savehalla-oj4d
---

`HelperSession.shutDown` (core/helper/HelperSession.kt:171) calls `pending.keys.toList()`. If another thread removes the last waiting call at the same time, `toList` throws NoSuchElementException. Nothing catches it, so the app stops. It occurred on the Thor while an old helper refused each connection.

## Tasks

- [x] A test that closes the session while calls end
- [x] Go through the keys without a copy
- [x] Look for the same pattern in other code

## Summary of changes

When the connection closes, the session goes through the open calls directly. It no longer copies the list first, which failed if another thread removed the last call at that moment. A test closes 3,000 sessions from two threads at once. It fails with the same error on the old code.
