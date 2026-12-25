---
# savehalla-wa1a
title: Ten-second timeouts fail large uploads
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Give uploads and RomM's last step a longer read timeout and treat an existing file as sent.

PR 4: Background work, sign-in and screens. Found by: App code review, Core code review (app:I6, core:I11).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I6: Large game uploads fail at the last step because of OkHttp's 10-second read timeout

- Where: `P/work/SyncGraph.kt:114` (`OkHttpClient()` with defaults); `core/romm/RommGames.kt` `uploadGame`; `core/upload/GameUploader.kt:158-175`.
- Path: RomM 5.5.2's `/api/roms/upload/{id}/complete` joins every chunk into the final file before it answers (`backend/endpoints/roms/upload.py`, `_assemble_chunks`). If that takes over 10 s the client throws Unreachable, tries to cancel, and records the game as not sent. No scan is requested.
- Failure: a multi-GB disc on a NAS uploads in full, then counts as failed. RomM has already claimed the session, so it most likely finishes the file anyway. Later runs get "File already exists" (400) at `start`, twice a day, and the player is never told. The game stays "not in RomM" until RomM scans by itself.
- The same 10 s applies to slow catalog pages and to large save uploads that RomM is slow to process (plausible).
- Confidence: confirmed from both sources; the size at which it starts depends on the server's disk.
- Fix: use a client with a long read timeout for `complete` and uploads, and treat "already exists" as sent and waiting for a scan.

### Core code review I11: The default 10-second timeouts can repeat large uploads until real versions are pruned

Plausible: depends on how long RomM takes to answer.

- `app/work/SyncGraph.kt:113` builds `OkHttpClient()` with its default 10-second read timeout. `romm/RommHttp.kt` turns a timeout into `Unreachable`, which is retried with no limit.
- If RomM needs more than 10 seconds after the last byte to store and hash a large PS3 or Switch zip, each try is stored but reported as failed. Back up only sends `overwrite=true` (`backup/BackupRunner.kt:318`), and RomM skips its duplicate check then, so each retry adds a copy and "keep 10" pushes out the older versions. The same timeout can fail `complete` for large game uploads (`romm/RommGames.kt:37`).
- Fix: longer read timeouts for uploads and `complete`; after a timeout, look for the upload by hash as `uploadSave` already does for an unreadable answer.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Uploads, their last step, downloads and catalog pages wait up to 10 minutes for RomM's answer. A save upload that times out is looked up by its hash first. RomM saying a game file already exists counts as sent.
