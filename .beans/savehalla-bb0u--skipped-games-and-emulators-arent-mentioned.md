---
# savehalla-bb0u
title: Skipped games and emulators aren't mentioned
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Record the games a run leaves out, with the reason, and claim every save is in RomM only when there are none.

PR 3: Say what isn't backed up. Found by: Comment and docs review, Emulator save location review, Silent failure review (silent:I1, silent:I2, silent:I3, comments:I1, comments:I2, emu:All-low).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I1: A matched game sigil can't identify is never backed up, with no sign

- `core/backup/SaveLocator.kt:67`, `core/backup/BackupRunner.kt:239`, `core/library/LibraryScanner.kt:113-116`, `app/sigil/SigilGameIdentifier.kt:14`
- `Sigil.extract` turns every SigilException into null (checked in the AAR's bytecode). The game is stored with `identity = null`. It can still match RomM by hash, name or the player's answer, so Games shows "Matched by file". `locateOne` then returns no files, nothing is collected, and no record or error is written.
- It sticks: `reuse()` keeps the null identity until the file's size or time changes, so a passing read error or a later sigil fix never gets another try.
- RetroArch and WatermelonDS are unaffected (`withStemIdentity`). SaveHalla passes sigil no keys, so an encrypted Switch file without a title ID in its name is a likely trigger.
- Confirmed for the silence and the stickiness; plausible for which files trigger it.
- Fix: identify again when the stored identity is null. Note matched games without an ID on Games and in the headline. Use `extractOrThrow` and tell IO from "unknown".

### Silent failure review I2: Files found for a game, but sigil returns no saves: nothing is recorded

- `core/backup/BackupRunner.kt:270` (`NoSaves -> Step.Next`), `app/sigil/SigilSaveCollector.kt:55-57`
- `collect` holds only games with located save files (`BackupPlanner.needsCollect`), so NoSaves here means the locator and sigil disagree. The run ends `Done`, any old row stays "uploaded", and the headline says all is in RomM. It repeats every sync. `BackupRunnerTest.noSavesSkipsTheGame` pins this behaviour.
- Likely trigger: the locator reads every card (`CARD_EXTENSIONS`), so a save on a card outside the slots sigil reads, such as Dolphin's card B, is located and then dropped.
- Confirmed for the silence; plausible for the trigger.
- Fix: record "Found save files but couldn't back them up" on the game, naming the files. If some cases are harmless, exempt those by name.

### Silent failure review I3: Runs that back up nothing end as success

- `core/sync/EmulatorSync.kt:329-330` with `app/work/SyncEmulatorWorker.kt:88-94,147`; `core/melonds/MelonPlanner.kt:34-35,59`; `core/sync/EmulatorSync.kt:451-457`
- (a) `NO_SAVE_ROOT` with no earlier root: `report` returns success and the worker clears `emulatorErrors`. The only trace is a missing "Saves in" line on Emulators. Azahar has no default root, so a `CITRA_DIRECTORY` link SaveHalla can't resolve lands here every time.
- (b) WatermelonDS with a save folder from another provider: `groups = emptyList(), noCore = emptySet()`, then `merge([])` gives `Done(0, 0)`. `docs/emulators.md` says those games "wait"; the app never says so.
- (c) RetroArch games with no core get a note on Games only. The same note ("Play it once in RetroArch") shows when the real cause is an unparseable history (`core/retroarch/RetroArchHistory.kt:25-29`), a missing `.info` file, or a playlist over 1 MB, where playing it may not help.
- (d) Games not in RomM have a note on Games, but the headline still claims every save.
- Confirmed.
- Fix: record an emulator problem for (a) and (b). Let `SyncResult.Ran` carry skipped games with a reason. Say "Every save" only when none were skipped, or reword it to what is known.

### Comment and docs review I1: "Every save is in RomM" is shown when some saves aren't

- Claim: `strings.xml:13` (status headline), `:210` (ongoing notification), `:207` (channel).
- Code: `core/status/StatusModel.kt:96-107`. `AllInRomm` is the fallback once nothing is pending, failing or uploading and at least one upload ever happened. It doesn't look at:
  - games not in RomM (dropped as targets in `core/sync/EmulatorSync.kt:572-576`)
  - RetroArch games with no known core (`SyncRecords.noCore`)
  - games matched by hash or name but with no ID (I2)
  - WatermelonDS with a save folder SaveHalla can't reach: `core/melonds/MelonPlanner.kt:34-35,59` returns no groups and an empty `noCore`, so no screen says so
  - an emulator whose save folder was never found (`NO_SAVE_ROOT` is reported as success, `app/work/SyncEmulatorWorker.kt:147`)
- Correction: say what is known, such as "Every save SaveHalla found for games in RomM is uploaded", or count the games left out and show the number.

### Comment and docs review I2: A game with no readable ID matches but is never backed up; the docs imply it is

- Claim: `docs/emulators.md:236` ("other Wii U files are matched by their hash or name"); `docs/how-it-works.md:156-169` presents hash and name as full matches.
- Code: `core/backup/SaveLocator.kt:67` finds no files for a game with no identity, `core/backup/BackupRunner.kt:239` drops it, `core/sync/PullRunner.kt:119-120` refuses to restore it. Only RetroArch and WatermelonDS games get a stand-in ID (`EmulatorSync.kt:282-286`). No error is recorded, and the Games screen shows "Matched by file" or "Matched by name".
- Effect: taking the doc's own statement that sigil identifies only `.wua`, Cemu games as `.wud`, `.wux` or `.rpx` match and never sync, silently. (I did not verify sigil's Wii U support myself.)
- Correction: "Only `.wua` files can be backed up. Other Wii U files are matched to a RomM game, but SaveHalla can't tell which save is theirs." Add the general rule to how-it-works.

### Emulator save location review All-low

- MEDIUM: a game whose files are found but which has no save where SaveHalla looks gives `NoSaves`, and BackupRunner moves on without a message. That is why most findings above are silent.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Records keep the games left out with the reason (LeftOut), which the Games screen shows and the headline counts. Kept in the records instead of on SyncResult.Ran, since the screens read those. Save files sigil finds no save in are noted on the game, except an installed game's own files and blank cards. A missing save root and an unreachable WatermelonDS folder are emulator problems.
