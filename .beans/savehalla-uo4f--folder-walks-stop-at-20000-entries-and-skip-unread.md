---
# savehalla-uo4f
title: Folder walks stop at 20,000 entries and skip unreadable files without saying so
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T20:28:24Z
parent: savehalla-9d3c
---

Saves past the cut aren't backed up, and in two-way sync such a game can be pulled without a safety copy.

PR 4: Background work, sign-in and stored state. Found by: Core code review, Silent failure review (code-core 8, silent-failures I1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 8: Walks stop at 20,000 entries without saying so

`core/files/FolderWalk.kt:53`, used by `core/sync/EmulatorSync.kt:500-511`

`FolderWalk.walk` returns `TERMINATE` at `MAX_ENTRIES`, and neither the helper's `Entries` nor `SaveRootAccess.walk` says the list was cut short. A RetroArch group with `savefiles_in_content_dir`, or a melonDS beside-the-game group, walks a ROM folder 12 levels deep, and arcade or full-set folders pass 20,000 files. Saves past the cut silently drop out of the snapshot and are never backed up. In two-way mode such a game looks like it has no local save (`hasSave == false`), so it is decided DOWNLOAD with `located` empty. No safety copy is made, and the sigil restore gets a listing that lacks the existing file. Whether that file is overwritten then depends only on sigil.
Fix: return a truncated flag (this changes the protocol, so bump `HelperProtocol.VERSION`). In `EmulatorSync`, don't plan pulls from a truncated snapshot (or skip the run with a status), and record why.

### Silent failure review I1: A walk silently truncates at 20,000 entries and skips unreadable entries; whatever is left out looks like "no save"

- `core/files/FolderWalk.kt:41-44,53`, used by `HelperRequestHandler.walk` and `LocalRootAccess.walk`. The `Entries` reply has no "truncated" flag.
- Scenario: a save or state folder with many entries, or one that the helper's or app's process can't open, drops files from the snapshot. For those games `plan.entries` is empty, so `TwoWayPlanner.kt:300` reports `hasSave=false`, `SyncDecision` gives DOWNLOAD, and `pullSave` runs with `located=[]`. No safety copy is made. The `listing` handed to sigil also lacks the files, so only sigil's own conflict check protects them. In backup-only mode those games are simply never backed up, with no sign of it.
- Fix: return a `truncated`/`skipped` flag in `Entries` and from `FolderWalk`. When it is set, stop the run with an error (or at least block pulls and record an error) instead of planning from a partial snapshot.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

FolderWalk returns Walked(entries, truncated); truncated past MAX_ENTRIES (exactly MAX is complete) or when it skips something it couldn't open. Entries carries it (HelperProtocol.VERSION 6); SaveRootAccess.walk returns Walked?. SaveSnapshot.truncated: EmulatorSync runs backup-only with a fallback note, and glance gives no LaunchGlance for that folder. Tests: HelperRequestHandlerTest.walkPastTheLimitSaysTruncated, walkSkipsAFolderItCannotOpen; EmulatorSyncTest.truncatedWalkPlansNoPulls.
