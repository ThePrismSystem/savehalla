---
# savehalla-jp4o
title: The first sync syncs every emulator twice
status: completed
type: bug
priority: normal
created_at: 2026-12-31T04:53:51Z
updated_at: 2026-12-31T05:22:49Z
parent: savehalla-s2cm
---

The helper's start queues a catch-up check of all emulators while their first sync is still queued or running.

## Summary of Changes

The check at the helper's start skips each emulator whose sync still has to finish.
