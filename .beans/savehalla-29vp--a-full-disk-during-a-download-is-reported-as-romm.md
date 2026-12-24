---
# savehalla-29vp
title: A full disk during a download is reported as RomM unreachable and retried forever
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:36:27Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Silent failure review (silent-failures M6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M6: Silent failure review

`core/romm/RommHttp.kt:58,157-158`: a failure writing the local download (ENOSPC) becomes `Unreachable`, so it retries forever and the status says "RomM can't be reached".

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

RommHttp.download writes through its own copy loop: a failed write throws DownloadNotWritten (an IOException, not RommException.Unreachable); PullRunner records it as the game's error instead of retrying. Tests: RommClientTest.downloadThatCantBeWrittenIsNotUnreachable, PullRunnerTest.downloadThatCantBeWrittenFailsThePull.
