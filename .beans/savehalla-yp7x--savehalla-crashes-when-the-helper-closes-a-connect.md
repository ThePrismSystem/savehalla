---
# savehalla-yp7x
title: SaveHalla crashes when the helper closes a connection during a call
status: todo
type: bug
priority: high
created_at: 2026-12-30T17:41:50Z
updated_at: 2026-12-30T17:41:50Z
parent: savehalla-oj4d
---

`HelperSession.shutDown` (core/helper/HelperSession.kt:171) calls `pending.keys.toList()`. If another thread removes the last waiting call at the same time, `toList` throws NoSuchElementException. Nothing catches it, so the app stops. It occurred on the Thor while an old helper refused each connection.

## Tasks

- [ ] A test that closes the session while calls end
- [ ] Go through the keys without a copy
- [ ] Look for the same pattern in other code
