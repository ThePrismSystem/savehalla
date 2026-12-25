---
# savehalla-4h51
title: File races and links the helper still follows
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:54:52Z
parent: savehalla-7zrk
---

Bound the read itself, look at links without following them, and read labels without following links.

PR 5: Root helper security. Found by: Root helper security review (helper:L4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Root helper security review L4: L4 (low) Remaining file races and link-following

- Attacker: a compromised emulator.
- core/helper/HelperRequestHandler.kt:134-137: the 1 MiB check comes before a read to end of file, so a file that keeps growing can exhaust memory. An OutOfMemoryError is rethrown (line 35) and ends the helper. Confirmed.
- HelperRequestHandler.kt:113, 155: `exists`/`length`/`lastModified` follow links, so a listing shows size and time of a link's target anywhere on the device. It goes to SaveHalla, not the attacker. Confirmed.
- core/files/FolderWalk.kt:72: the walk opens subfolders by path, so a folder swapped for a link mid-walk could list names elsewhere. Plausible.
- app/helper/OsFileOwnership.kt:42: `getxattr` follows a link swapped in after the check, so a new file could get the wrong label. Plausible.
- Fix: bound the read itself, use lstat for entries, walk through pinned descriptors, read the label through an O_NOFOLLOW descriptor.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

ReadText reads at most 1 MiB however much the file grows. A listing describes each name itself and leaves links out. The walk opens each folder in the one above it without following links (PinnedFolders). The owner, mode and label to copy come from one descriptor opened with O_NOFOLLOW.
