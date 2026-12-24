---
# savehalla-8vfn
title: Unexpected errors kill the root helper and leave held emulators paused
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:16:24Z
parent: savehalla-xcni
---

Only IOException is caught. A dangling symlink, a file deleted during a listing, an lstat outside its guard or a requireNotNull kills the helper, and an emulator it was holding stays frozen.

PR 1: Stop silent data problems. Found by: App code review, Core code review, Silent failure review, Test coverage review (code-core 1, code-app I4, silent-failures I9, tests I8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 1: A dangling symlink in a listed folder kills the root helper, and held emulators stay frozen

`core/helper/HelperRequestHandler.kt:96` (also `:26-32`)

`list()` maps every child through `requireNotNull(it.entry(it.name))`. `File.exists()` follows links, so a dangling symlink, or a file deleted between `listFiles()` and `exists()`, gives `null`, and `requireNotNull` throws `IllegalArgumentException`. `handle()` catches only `PathRejected` and `IOException`, and `HelperServer.Client.serve` catches only `IOException`. The exception reaches the thread's default handler, and in an `app_process` started through RuntimeInit that handler (KillApplicationHandler) kills the process. Sigil lists save folders through `ListDir` (`RootFileAccess.list`) on every collect and restore, including the launch-time pull, which runs while the emulator is SIGSTOPped. `LaunchGate` lives only in the helper, so if the helper dies mid-pull, nobody sends SIGCONT and the emulator stays frozen until the player force-stops it.
Scenario: Android/data/<emu>/files/saves contains a symlink to a removed SD-card folder. The launch popup's pull lists the folder, the helper dies, and the game hangs on a black screen.
Fix: map a missing child to a skipped entry (`mapNotNull`), or report it as a non-directory with size 0. Also catch `RuntimeException` in `handle()` and return `Failure(IO)`, so no request can take the helper down.

### App code review I4: A `RuntimeException`/`ErrnoException` in any helper thread kills the helper and leaves held emulators frozen

- **Where:** `P/helper/HelperServer.kt:200-210` (`serve()` catches only `IOException`). `HelperRequestHandler.handle` also catches only `PathRejected`/`IOException`. The helper is started by `app_process`, whose `RuntimeInit.commonInit` installs `KillApplicationHandler`, so any uncaught exception in any thread kills the process.
- **Concrete triggers:**
  - `P/helper/OsFileOwnership.kt:25` and `:33`: `Os.lstat` runs outside `attempt`. `ErrnoException` is not an `IOException`, so an emulator deleting its save between `target.exists()` and `lstat` (`HelperFileWriter.start`) crashes the helper. `Os.close(fd)` at `:59` is the same.
  - `HelperRequestHandler.kt:107`: `requireNotNull(it.entry(it.name))` throws when a file listed by `ListDir` is deleted or renamed before its stat. Another client's `.savehalla-part` rename can do it.
- **Effect:** Backups stop. With the `script` starter, the player has to restart the helper by hand. Any emulator held at that moment is never sent `SIGCONT`, because only `Stop` releases holds. That contradicts the phase-2 ruling that "the game never waits on a crash".
- **Fix:** Catch `Exception` per request in `serve()`/`answer()` and answer `Failure(IO)`. Move `lstat`/`close` inside `attempt`. In `HelperMain`, set a default uncaught handler that calls `gate.releaseAll()` and sends `SIGCONT` before exiting. Optionally record held pids in a file so the next helper can resume them.

### Silent failure review I9: A non-IO exception on a helper client thread kills the helper process; held emulators stay frozen

- `app/helper/HelperServer.kt:200-210` (catches only IOException), `core/helper/HelperRequestHandler.kt:26-32,96` (`requireNotNull(it.entry(...))` when a file goes away between `listFiles()` and `entry()`), `app/helper/OsFileOwnership.kt:25,33,59` (`Os.lstat` and `Os.close` are outside `attempt`; `ErrnoException` isn't an IOException)
- Scenario: the uncaught exception reaches app_process's default handler, which kills the helper. Any emulator held with SIGSTOP at that moment stays stopped (`releaseAll` runs only on `Stop`), and the app sees only "helper stopped".
- Fix: in `HelperRequestHandler.handle`, catch `RuntimeException` and `ErrnoException` and return `Failure(IO)`. In `list()`, use `mapNotNull` instead of `requireNotNull`. Add a `Thread.setDefaultUncaughtExceptionHandler` in `HelperMain` that calls `releaseAll()` before exiting.

### Test coverage review I8: Non-IO exceptions in a helper client thread have no test.

- Code: `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/helper/HelperRequestHandler.kt:96` uses `requireNotNull(it.entry(it.name))`, which throws `IllegalArgumentException` when a child file vanishes between `listFiles()` and `exists()`. `handle()` catches only `PathRejected` and `IOException`, and `HelperServer.Client.serve()` catches only `IOException`.
- The bug it lets through: the client thread dies. Under app_process's default handler this can kill the helper. Any emulator it SIGSTOPped for a hold is never resumed, because only the Stop request releases holds.
- Tests to add: a `HelperRequestHandlerTest` case where `ListDir` hits a vanishing child, expecting the child skipped or a Failure. Also a test that any `RuntimeException` becomes a Failure response.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

HelperRequestHandler.handle answers any Exception with Failure(IO) (Errors still end the process). ListDir leaves out a child that's gone or a link to nothing. OsFileOwnership's lstat and close go through attempt(). HelperMain installs an uncaught-exception handler that releases every hold (SIGCONT) before the default handler ends the process. Tests: HelperRequestHandlerTest.fileDeletedDuringAWalkIsSkipped, HelperRequestHandlerTest.requestThatThrowsAnswersAFailure, HelperRequestHandlerTest.danglingSymlinkDoesNotEndTheWalk (guard; the walk already skipped it), device HelperDeviceTest.listingWithADanglingLinkKeepsTheHelperUp.
