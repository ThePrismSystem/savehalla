---
# savehalla-0xov
title: Failed pulls use up the player's conflict answers
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:03:23Z
parent: savehalla-03b8
---

A helper that went away also counts as a failure for each game.

PR 3: Two-way sync and the launch check. Found by: Core code review, Silent failure review (silent-failures I12, code-core S5, code-core S6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I12: Failed pulls still use up the player's conflict answers, and a helper loss is taken as a per-game failure

- `core/sync/TwoWayPulls.kt:76`, `core/sync/TwoWaySync.kt:95`, `core/sync/PullRunner.kt:201-208,288-290` (`catch IOException` also catches `HelperGone`, unlike `BackupRunner.copied`)
- Scenario: the player answers KEEP_ROMM. The pull fails (sigil NO_SPACE, or the helper goes away: each remaining pull records "…: The helper isn't answering" and carries on). `pulls.stop` is null, so `useAnswers` removes the answer. The next run detects the same conflict and asks again, and the CONFLICT row hides the game's `lastError`, so the player never learns why their choice didn't stick.
- Fix: in `PullRunner`, rethrow `HelperGone` (as `BackupRunner.copied` does). Remove only the answers of steps that succeeded (keep the answer when `Failed`), and show the last error on the conflict screen.

### Core code review S5: Core code review

`core/sync/TwoWayPulls.kt:76` with `core/sync/TwoWaySync.kt:95`: a `PullOutcome.Failed` doesn't stop the run, so `useAnswers` consumes a KEEP_ROMM answer whose pull failed, and the player is asked again next time. Keep answers whose pull failed.

### Core code review S6: Core code review

`core/sync/PullRunner.kt:206, 288`: `HelperGone` is an `IOException`, so a helper that goes away mid-pull turns into per-game `lastError`s (and consumed answers) instead of a `Retry` for the whole run. Rethrow `HelperGone`, as `BackupRunner.copied` does.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PullRunner rethrows HelperGone from the safety copy and the state write, as BackupRunner.copied does; TwoWayPulls turns it into a Retry for the whole run. Pulls carries the conflict keys of failed pulls, and useAnswers keeps those answers. The conflict screen shows the game's last error under the question. Tests: TwoWaySyncTest.failedPullKeepsTheAnswer, helperGoneMidPullRetriesTheRun; PullRunnerTest.helperGoneEndsTheRunForARetry; ConflictScreenDeviceTest.answerThatDidntGoThroughSaysWhy.
