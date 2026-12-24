---
# savehalla-s7ef
title: Reading a file through the helper loops forever when the file shrinks
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T17:26:48Z
parent: savehalla-i33f
---

Fold the two helper read loops into one while fixing it.

PR 2: Security and the root helper. Found by: App code review, Simplification review (code-app I8, simplify A10).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I8: `RootFileAccess.read` spins forever when a file shrinks after its `Stat`

- **Where:** `P/files/RootFileAccess.kt:53-58` (loops until `count < 0`) and `:137-154` (`HelperReadable.read` returns `-1` only when `position >= size`, where `size` was stat'd at open).
- **What goes wrong:** Suppose a file is truncated or rewritten smaller between `open()` and the reads. The helper answers `Data(eof=true)` with 0 bytes, `HelperReadable.read` returns `0`, `position` never advances, and the loop sends a helper `Read` forever. Because it runs inside `runBlocking`, cancelling the worker (WorkManager's 10-minute stop) can't end it. This can happen in the periodic check: when the status service isn't running, `RunningEmulators` is empty, so backups run against open emulators (S3). It can also happen through `XboxDrive.entries`.
- **Fix:** In `HelperReadable.read`, return `-1` when `filled == 0` and the response is `eof`. In `read()`, treat a `0` return as the end, or raise `IOException("file changed while reading")`.

### Simplification review A10: Helper reads and "missing or throw" exist in two forms

- Reads:
  - `app/helper/HelperRootAccess.kt:74-87` (`chunks`) stops on `eof || bytes.isEmpty()`.
  - `app/files/RootFileAccess.kt:44-60` plus `HelperReadable.read` (`:137-155`) loops on `count < 0` only. This is code-app I8's endless loop.
- Missing-or-throw:
  - `RootFileAccess.kt:163` has a private `missingOrThrow`.
  - `HelperRootAccess.kt:42` writes the same thing inline.
  - `HelperRootAccess.exists`/`readText` (`:31-34`) skip it and turn every failure into "missing".
- **Change:**
  - Move `missingOrThrow` to `core/helper` next to `describe`, and use it in `HelperRootAccess.exists/readText/walk`.
  - Make `RootFileAccess.read` stop the way `chunks` does (or share one `HelperSession.readChunks(path, consume)` in core).
- **Do together with:** code-app I8 (the endless loop) and silent-failures C4/I6 (exists/readText that hide failures). Those fixes then remove code instead of adding a third variant.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

HelperReadable.read throws IOException("<path> changed while it was read") when the helper reports the end of the file short of the size it had when opened. RootFileAccess.read and HelperRootAccess copy/sha256 share one loop, HelperSession.readChunks in core, which ends at the helper's end of file. missingOrThrow moved to core/helper next to describe; HelperRootAccess.exists, readText and walk use it. Test: RootFileAccessTest.fileThatShrinksEndsTheRead.
