---
# savehalla-0ixf
title: A game that outlasts the job limit restarts from zero
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Run game uploads as a foreground worker and try the other games first after a stopped one.

PR 4: Background work, sign-in and screens. Found by: App code review (app:I7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I7: A game that takes longer than the job limit restarts from zero and blocks the games after it

- Where: `P/work/UploadGamesWorker.kt:33-64`; `core/romm/RommGames.kt` `uploadGame`.
- Path: the worker is an ordinary background job with no foreground info. Android normally stops such jobs after about 10 minutes. Cancelling cancels the RomM upload session, nothing resumes, and the next run starts with the same first missing game.
- Failure: a 15 GB game at 15 MB/s needs about 17 minutes. It is resent from the start on every run, and later games in the list never go up.
- Confidence: plausible (Android may let a job run longer when the device is idle).
- Fix: a user-initiated data transfer job on Android 14+, or a `dataSync` foreground worker; or keep the upload ID and resume at the next chunk. Try other games first after a stopped one.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The upload runs as dataSync foreground work while a game is sent. Android may refuse that from the background; the upload then goes on as an ordinary job. UploadRecords.stopped notes a game whose upload was cut short, and it goes after the others next time.
