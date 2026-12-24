---
# savehalla-9hcr
title: Helper reads open whatever is at the path, including a FIFO that blocks forever
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T16:52:11Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: Core code review (code-core S2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S2: Core code review

`core/helper/HelperRequestHandler.kt:106` and `:177`: `Read`/`ReadText` open whatever is there. A FIFO the emulator leaves in its folder blocks the helper's client thread forever, and `HelperSession.call` (`core/helper/HelperSession.kt:71`) has no timeout, so the sync worker hangs too. Require `Files.isRegularFile(path, NOFOLLOW_LINKS)`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The helper reaches every path through PinnedFolders: it opens the allowed folder, then each folder below it one name at a time with O_NOFOLLOW, and works by /proc/self/fd/<n>/<name> paths (ProcFolders on Android, PathFolders on the JVM). A folder swapped for a link is refused (PathRejected); Read and ReadText open the file without following a link and with O_NONBLOCK, and take only regular files (Read answers BAD_REQUEST, ReadText null for anything else). Writes make missing folders, the part, the rename and removal inside the opened folder, and abandon() deletes parts the same way. Tests: HelperRequestHandlerTest.folderSwappedForALinkAfterTheCheckIsRefused, readThroughAFolderSwappedForALinkIsRefused, fifoIsRefused; ProcFoldersDeviceTest (5 tests on the device).
