---
# savehalla-1fug
title: Messages that claim more than SaveHalla knows
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Reword the strings the docs review listed.

PR 3: Say what isn't backed up. Found by: Comment and docs review (comments:I3, comments:S1, comments:S2, comments:S3, comments:S4, comments:S10, comments:S11, comments:S12, comments:S13, comments:S14, comments:S15, comments:S16, comments:S17).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Comment and docs review I3: "The save you don't keep isn't lost" is false for save states, and half true for saves

- Claim: `strings.xml:106`, `docs/how-it-works.md:78-79`, `PRODUCT.md:111` ("A save is never lost").
- Code: `app/ui/conflict/ConflictScreen.kt:82-83` shows the note for state conflicts too. RomM keeps one state per file name and replaces it (`core/romm/RommModels.kt:105`). "Keep this device's" on a state uploads over RomM's with no download or safety copy (`core/sync/TwoWayStep.kt:60-69`, `core/backup/BackupRunner.kt:367-391`), so RomM's state is gone.
- For saves, SaveHalla makes a 30-day copy only when RomM's is chosen (`PullRunner.kt:192-216`). When the device's is chosen, only RomM's older versions hold the other one, up to the versions setting.
- Correction: separate text per choice and for states: "Keeping this device's state replaces the one in RomM for good."

### Comment and docs review S1

- S1. `strings.xml:74` "RomM has no saves of this game yet": also shown when the game has saves in a slot that isn't listed (after switching from Back up only to two-way, `Settings.kt:81-82`) and when no match, client or device ID was found (`VersionsViewModel.kt:89-90`). Say "no saves in this device's slot".

### Comment and docs review S2

- S2. `strings.xml:58` "Every game is in RomM": also shown before RomM's games are read, because no game has a match yet (`app/ui/games/GamesViewModel.kt:44-52`).

### Comment and docs review S3

- S3. `strings.xml:34,219` "upload failed" / "Couldn't upload": failed downloads and restores set the same `lastError` (`PullRunner.kt:294-306`; `SyncEmulatorWorker.kt:176-178`). Use "sync failed".

### Comment and docs review S4

- S4. `strings.xml:229` "It'll come down next time the game starts or closes": also used when the popup can't be drawn (`app/launch/LaunchGuard.kt:106-109`). If the player saves in that session it becomes a conflict instead. Point to the Status screen.

### Comment and docs review S10

- S10. `strings.xml:134` "Starts the helper after every restart": not with Run script as Root on firmware that has no boot script (`StartHelperWorker.kt:36`).

### Comment and docs review S11

- S11. `strings.xml:186` says the helper reads saves with root; in two-way sync and restores it also writes and deletes. Setup is where consent is given, so say it there.

### Comment and docs review S12

- S12. `strings.xml:189` leaves out Run script as Root, and can't appear: `ScriptStarter.available()` is always true (`ScriptStarter.kt:22`), so `starters` is never empty and `LaunchResult.NoRoot` (`app/start/HelperLauncher.kt:19-20`) is unreachable. A device without root is told to use a menu it may not have.

### Comment and docs review S13

- S13. `strings.xml:50,159` "Last check with RomM": it is when RomM's game list was last read, about once a day (`StatusViewModel.kt:123-127`, `EmulatorSync.kt:520-539`), not the last contact.

### Comment and docs review S14

- S14. `strings.xml:144` "until you sign in again": signing out also clears `backupStarted` (`app/account/AccountRepository.kt:50-54`), so the player must press Start backing up again too.

### Comment and docs review S15

- S15. `strings.xml:66` "Wi-Fi only": the rule is an unmetered network (`app/work/UploadGamesWorker.kt:72`), so metered Wi-Fi doesn't count. how-it-works has it right.

### Comment and docs review S16

- S16. `strings.xml:77` can be read as sending the version to RomM after 30 days. Split the sentence.

### Comment and docs review S17

- S17. `strings.xml:131` "the last N saves of each game": the limit is per slot, so per device in Back up only (`RommClient.kt:87-92`). The default of 10 (`Settings.kt:24`) is documented nowhere.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Reworded each string the review listed. The conflict note says what each choice does, with its own text for save states. The Games screen says when RomM's games haven't been read yet. The Run script as Root steps name the root managers for a device without that menu. how-it-works has the default of 10 versions and that it counts per slot; PRODUCT.md names the save state exception.
