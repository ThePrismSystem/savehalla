---
# savehalla-026n
title: A token RomM refuses before any upload doesn't sign out
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-25T00:07:36Z
updated_at: 2026-12-25T00:16:50Z
parent: savehalla-0wo0
---

Found by the device test for the sync job (Task 6.4, savehalla-g96x).

When RomM refuses the device's token before any upload, as when the first run after setup reads RomM's games, the refusal ends the run as a plain failure. SaveHalla doesn't mark itself signed out or post the signed-out notification, so the player isn't told to sign in again. Uploads and the two-way listing already turn a refusal into the signed-out outcome.

- app/work/SyncEmulatorWorker.kt `failed`: a RommException.Unauthorized becomes RunFailure.Stop and Result.failure().

Fix: in `failed`, treat RommException.Unauthorized like the signed-out outcome: mark signed out, post the notification, and end the run.

## Checklist

- [x] Fix it, with a test that fails first
