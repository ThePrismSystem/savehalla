---
# savehalla-808i
title: An exception during a launch hold crashes the app and leaves the emulator paused
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:19:19Z
parent: savehalla-xcni
---

onHeld has no finally, so an unexpected exception skips the resume.

PR 1: Stop silent data problems. Found by: App code review (code-app I5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I5: An unexpected exception during a launch hold crashes the app and leaves the emulator stopped

- **Where:**
  - `P/service/SyncStatusService.kt:97`: `launch { guard.onHeld(...) }` is a child of `events` inside `follow`'s `coroutineScope`. A failure cancels `follow`, is rethrown out of `keepConnected` (`:77-84`), and reaches a `SupervisorJob` scope (`:43`) with no `CoroutineExceptionHandler`, so the process dies.
  - `P/work/WakeReceiver.kt:42-59`: same shape, no catch.
  - `P/launch/LaunchGuard.kt:37-79`: only `LaunchCheck` catches (`RommException`/`IOException`).
  - `P/launch/LaunchPrompt.kt:56-58`: has no `finally`, so `resume()` is skipped when a pull throws.
- **Concrete triggers:** `XboxFolderRestorer` throwing `IOException` or `HelperGone` during a launch pull (see I7); a `JsonFileStore.update` write failure in `conflicted()`; `ThorServiceStarter.start` rethrowing a remote `RuntimeException` (S8).
- **Effect:** The app process dies, taking in-flight workers with it, and the emulator stays `SIGSTOP`ped until the helper's 60-second limit.
- **Fix:** In `onHeld`, wrap the work in `try { … } catch (e: Exception) { log } finally { resume(held) }`, rethrowing `CancellationException`. Add a `CoroutineExceptionHandler` to the service and receiver scopes. Catch around `ensureRunning`/`follow` inside the `keepConnected` loop.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LaunchPrompt.ask resumes the emulator in a finally block, so a pull that throws still lets it run. LaunchGuard catches and logs anything look() throws (cancellation rethrown) and resumes in a NonCancellable finally. SyncStatusService's reconnect loop catches a failed connect or follow and keeps reconnecting, and both the service's and WakeReceiver's scopes get a CoroutineExceptionHandler. Test: device LaunchPopupDeviceTest.errorWhileHeldStillResumes. The same test file's conflict and answer lookups now use the package keys from savehalla-iy9e.
