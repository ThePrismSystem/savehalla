---
# savehalla-tejb
title: Failed game uploads give no reason
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Store and show the reason, stop on a refused token, and never send a missing track as an empty file.

PR 3: Say what isn't backed up. Found by: Silent failure review (silent:I8, silent:M10).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I8: "Upload games RomM doesn't have" fails without a word

- `core/upload/GameUploader.kt:158-175`, `:53-56`, `app/work/UploadGamesWorker.kt:58-63`
- Any RommException (401/403, 413, other 4xx) or IOException becomes `false`. No reason is stored, and `UploadNote` knows only NoPlatform and WaitingForScan. Games keeps saying "RomM has no game with this file or ID", and the upload is tried again twice a day. A sheet naming a missing track (`DiscFiles.of` null) is skipped the same way. The worker retries on Unauthorized without marking the sign-in refused.
- Confirmed.
- Fix: store the last error per game in `UploadRecords` and show it as a note, stop the run on Unauthorized and mark signed out, and don't repeat non-retryable errors until the file changes.

### Silent failure review M10

- **M10. A disc track that has gone may be sent as an empty file.** `core/upload/GameUploader.kt:142-147`, `core/romm/RommGames.kt:23-24,51`: `length()` of a missing file is 0, so there are no chunks, the file is never opened and `complete` is called. Plausible: RomM may refuse it. Fix: check `isFile` as `send` does.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

UploadRecords keeps why each game's last upload failed, and the Games screen shows it. A refusal isn't repeated until the file changes, a refused token stops the run and marks the sign-in, and a missing track is reported instead of sent empty.
