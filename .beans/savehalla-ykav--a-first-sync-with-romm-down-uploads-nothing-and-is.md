---
# savehalla-ykav
title: A first sync with RomM down uploads nothing and isn't retried
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-25T00:02:45Z
updated_at: 2026-12-25T00:16:50Z
parent: savehalla-0wo0
---

Found by the device test for the sync job (Task 6.4, savehalla-g96x).

A run that has no saved copy of RomM's games yet, and can't reach RomM, takes the empty copy as RomM's library: every game looks missing from RomM, nothing uploads, and the run ends as a success, so WorkManager never tries again. This happens on the first emulator close after setup when RomM is down or the network is gone (setup doesn't fetch the game list). The save waits until the emulator is closed again.

- core/sync/CatalogRefresh.kt `upToDate`: on a RommException it returns `cached()` even when the copy doesn't cover the watched platforms.

Fix: when RomM can't be read and the copy doesn't cover the platforms, rethrow, so the sync job (and the upload job) retry.

## Checklist

- [x] Fix it, with a test that fails first
