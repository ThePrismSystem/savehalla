---
# savehalla-b157
title: Saves are renamed into place without an fsync
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T17:11:12Z
parent: savehalla-i33f
---

On f2fs a power loss can leave an empty or partial save.

PR 2: Security and the root helper. Found by: Core code review (code-core S3).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S3: Core code review

`core/helper/HelperFileWriter.kt:90, 101` and `core/sync/LocalRootAccess.kt:56-67`: no fsync before the atomic rename. On f2fs a power loss soon after a pull can leave a zero-length save where the old one was. RomM and the safety copy still hold the data, but `channel.force(true)` before `Files.move` is cheap. `JsonFileStore` and `BootScript` already do it.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

HelperFileWriter and LocalRootAccess write the part through a FileChannel and call settle(), which forces it (force(true)) before Files.move. Tests: HelperRequestHandlerTest.writeIsForcedBeforeTheRename and LocalRootAccessTest.writeIsForcedBeforeTheRename, both with a RecordingChannel.
