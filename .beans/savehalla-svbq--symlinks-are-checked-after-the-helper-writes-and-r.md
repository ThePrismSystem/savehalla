---
# savehalla-svbq
title: Symlinks are checked after the helper writes, and reads aren't checked at all
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T16:52:11Z
parent: savehalla-i33f
---

An emulator racing the helper could have root create files outside the allowed folders.

PR 2: Security and the root helper. Found by: Core code review, Test coverage review (code-core 5, tests S7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 5: Root write path: the link check runs only after the part file is written, and the rename can still race

`core/helper/HelperFileWriter.kt:84-92, 36-47`

`check()` canonicalizes once, then `makeFolders`, `deleteIfExists(part)` and `newOutputStream(part, CREATE_NEW)` all resolve the parent folders again by path. `linkBetween` is checked only after the last part, just before `Files.move`. An emulator that owns the folder can swap a parent for a symlink after the check. Root then creates folders and `<name>.savehalla-part` (with the app's bytes, chowned per `likeFolder`) wherever the link points, before any check runs. It can swap back for the `linkBetween` check and swap again before `rename(2)`, moving the part over `<target dir>/<name>` outside the allowed folders. Reads (`Read`, `ReadText`) open the canonical path later, with links followed, which has the same time-of-check/time-of-use gap. The class comment promises "nothing here follows a link it could put in the way". That holds only for the last path component. Exploiting it takes a hostile emulator that wins the race, but this is the root boundary.
Fix: check `linkBetween(root, part)` before creating anything, not only at the end. Better, pin the folder: open each component from the allowed root with `O_NOFOLLOW|O_DIRECTORY` (`android.system.Os`, injected like `FileOwnership`), then create, write and rename through `/proc/self/fd/<dirfd>/<name>`. Open reads with `O_NOFOLLOW` and require a regular file.

### Test coverage review S7: Test coverage review

Reads are not link-safe the way writes are. `PathPolicy.check` (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/helper/PathPolicy.kt:51`) canonicalizes first, and `Read` and `Walk` open the path later. No test swaps a folder for a link between the check and the read.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The helper reaches every path through PinnedFolders: it opens the allowed folder, then each folder below it one name at a time with O_NOFOLLOW, and works by /proc/self/fd/<n>/<name> paths (ProcFolders on Android, PathFolders on the JVM). A folder swapped for a link is refused (PathRejected); Read and ReadText open the file without following a link and with O_NONBLOCK, and take only regular files (Read answers BAD_REQUEST, ReadText null for anything else). Writes make missing folders, the part, the rename and removal inside the opened folder, and abandon() deletes parts the same way. Tests: HelperRequestHandlerTest.folderSwappedForALinkAfterTheCheckIsRefused, readThroughAFolderSwappedForALinkIsRefused, fifoIsRefused; ProcFoldersDeviceTest (5 tests on the device).
