---
# savehalla-b7dq
title: A launch pull can outlast the 60-second hold
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:10:46Z
parent: savehalla-03b8
---

The pull after pressing A runs while the emulator is held, after a 45-second answer window, so files can be replaced under a running emulator. Its failure branches have no tests.

PR 3: Two-way sync and the launch check. Found by: App code review, Test coverage review (code-app I6, tests I6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I6: A pull after answering A can outlast the hold, so files are replaced under a running emulator

- **Where:** `P/launch/LaunchPrompt.kt:56-58` (pulls run after the answer), `:85` (`withTimeoutOrNull(answerMs)` with `ANSWER_MS = 45_000`, `:119`), and `P/work/WakeReceiver.kt:64` (`LIMIT_MS = 55_000`). `LaunchGate` ends an acknowledged hold 60 s after it started.
- **What goes wrong:** The popup opens after the ack plus up to 2 s of checking. An A press near the end of the 45-second window leaves about 10-13 s for the download, the safety copy and sigil's multi-file restore. With a large save or a slow or VPN'd RomM, the helper's hold-ticker sends `SIGCONT` mid-restore. Nobody is listening for `RELEASED` any more, because it was cancelled in `answer()`'s `finally`, so the emulator boots on a half-replaced save. In the receiver path, the restore blocks in `runBlocking` inside `RootFileAccess`, so the 55-second timeout can't interrupt it. The broadcast then overruns its 60-second deadline, the system kills the process mid-restore, and the safety copy is never put back.
- **Fix:** Derive the popup deadline from the hold's start: `holdStart + limit − pullBudget`. Keep collecting `RELEASED` during the pull and stop before the next write when it arrives, recording a conflict instead. Alternatively, add an "extend" request that the app sends while a pull is in progress.

### Test coverage review I6: The launch hold can expire during a pull, and the pull's failure branches have no tests.

- Code: `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/launch/LaunchPrompt.kt:57` pulls while the emulator is still held. The answer window is 45 s (`:119`) and the helper's limit for an acknowledged hold is 60 s (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/watch/LaunchGate.kt:13`).
- The bug it lets through: if the player answers late, or the download is slow, the helper resumes the emulator while the save is being restored. If `pull` throws, `resume` is never sent.
- `LaunchPopupDeviceTest`'s pull lambda always returns `Pulled` at once, so the `Conflict` branch at line 57 and the Failed and Retry outcomes never run.
- Tests to add: a pull returning `Conflict` must record the conflict; a pull that throws must still send Resume. Also cover the case where the pull outlasts the hold, either by waiting on the RELEASED event or by stopping before writing.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The popup waits min(45 s, hold start + 60 s hold limit - 15 s pull budget - now) (LaunchAnswer.answerWindowMs; hold start passed from the HELD event, or the wake broadcast's new 'at' extra). LaunchPrompt watches RELEASED through the answer and the pulls; Held.released stops further pulls and, through PullPass.proceed, a pull that downloaded but hasn't written yet (it answers Conflict and a conflict is recorded). Tests: LaunchAnswerTest.popupDeadlineLeavesTimeForThePull, releaseDuringThePullStopsBeforeWriting; PullRunnerTest.releasedHoldStopsThePullBeforeWriting; LaunchPopupDeviceTest (6 tests).
