---
# savehalla-n4v2
title: 'Docs: what is backed up, and when'
status: completed
type: task
priority: normal
tags:
    - pr-8
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:49:22Z
parent: savehalla-v9ew
---

Correct the README, how-it-works and emulator docs.

PR 8: Docs, types and simplification. Found by: Comment and docs review (comments:I4, comments:I7, comments:I10, comments:I11, comments:S5, comments:S6, comments:S7, comments:S18, comments:S19, comments:S20).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Comment and docs review I4: Save states aren't kept per device or versioned; the docs never say so

- Claim: `docs/how-it-works.md:23-27` (Back up only uses a slot named after the device), `:83` (each upload kept as a version). Both are true of saves only.
- Code: `core/romm/RommClient.kt:107-117` uploads a state with no slot and no overwrite check; `RommModels.kt:105`. Two devices in Back up only mode with the same game and state slot overwrite each other's state in RomM. The Versions screen lists saves only (`core/sync/Versions.kt:72-82`).
- Correction: add "Save states have no slots or versions in RomM: the newest upload of a state replaces the last one, from any device."

### Comment and docs review I7: "Back up only never changes a save on the device" ignores Restore

- Claim: `README.md:23-24,166-167`, `docs/how-it-works.md:23-24`, `strings.xml:120` ("Nothing on this device is replaced").
- Code: Restore works in Back up only mode. `Settings.versionSlots` (`core/settings/Settings.kt:81-82`) has a case for it, and neither `app/ui/versions/VersionsViewModel.kt:146-174` nor `PullRunner.restoreVersion` checks the mode. how-it-works line 86 itself describes it.
- Correction: "never changes a save unless you restore an older version yourself".

### Comment and docs review I10: The README promises save states for every emulator

- Claim: `README.md:15,133`; `strings.xml:201`.
- Code: 11 of the 19 definitions have no `states`: aps3e, armsx1, armsx3, asterwake, banana-native, cemu, eden, hakux, peanuts, vita3k, xendroid. `docs/emulators.md` says so per emulator, but the README's table doesn't.
- Correction: add a "Save states" column to the table at `README.md:57-76`.

### Comment and docs review I11: Resume and auto states aren't backed up, and no doc says so

- Claim: `docs/emulators.md:104,141,333`. The DuckStation source note at line 109 even names `<serial>_resume.sav`.
- Code: slot patterns take digits only: `duckstation.json` `_(?<slot>\d+)\.sav`, `pcsx2.json` `\.(?<slot>\d{2})\.p2s`, `retroarch.json` `\.state(?<slot>\d*)`. The resume state, often the one a player relies on, is skipped.
- Correction: add "The resume state isn't backed up" to each, and "auto states" for RetroArch.

### Comment and docs review S5

- S5. `docs/how-it-works.md:50-54` "the choice waits on the Status screen": only until the next sync. `core/sync/TwoWaySync.kt:115-142` recalculates conflicts, so RomM's save comes down unasked if the device's didn't change.

### Comment and docs review S6

- S6. Deletions are undocumented: in two-way sync a save deleted on the device comes back from RomM (`core/sync/SyncDecision.kt:18`), and one missing from RomM is uploaded again (`:19`). Add a line to how-it-works.

### Comment and docs review S7

- S7. `docs/how-it-works.md:3-5,13`: the app reads and writes saves in shared storage itself, without the helper (`core/sync/RoutedRootAccess.kt:7-16`, `app/files/FileAccessFor.kt:13`). This covers Azahar, WatermelonDS and any folder moved there. The write guarantees in the helper section describe the helper only.

### Comment and docs review S18

- S18. `docs/how-it-works.md:139` and `README.md:140-141` ("Tap the notification"): the notification has no button. Tapping it opens the app (`app/service/Notifier.kt:142-149`), which starts the helper only through the status service, so not with the notification set to "Only when needed".

### Comment and docs review S19

- S19. `docs/how-it-works.md:156-167`: the player's earlier answer is checked first, not last (`core/match/Matcher.kt:35`), and a hash match counts only on the same system (`core/match/RommCatalog.kt:27`). `PRODUCT.md` has the order right.

### Comment and docs review S20

- S20. `docs/how-it-works.md:174` (game uploads): only games on systems of the emulators you turned on are sent (`UploadGamesWorker.kt:38,53-57`).

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The README, how-it-works and emulator docs say what Back up only and Restore change, which emulators' states are backed up, that states have no versions, that resume states are skipped, what a deletion does, when a choice stops waiting, and which games are uploaded. Two strings in the app changed with them.
