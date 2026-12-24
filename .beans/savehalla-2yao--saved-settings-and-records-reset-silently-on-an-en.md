---
# savehalla-2yao
title: Saved settings and records reset silently on an enum rename, an older APK or a damaged file
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:05:42Z
parent: savehalla-9d3c
---

Settings lose the sign-in, and lost two-way records turn every game into a conflict.

PR 4: Background work, sign-in and stored state. Found by: Silent failure review, Type design review (types 5, silent-failures I8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review 5: Persisted enums can't be renamed or extended without silently wiping the store

- **Where:**
  - `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/store/JsonFileStore.kt:27-31,60-66`
  - `Settings.kt:57,60` (`NotificationMode`, `SyncMode`)
  - `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/Conflicts.kt:30` (`Choice`, in `SyncRecords.answers`)
- **Risk:** The enums have no `@SerialName` and the JSON has no `coerceInputValues`. Any decode failure moves the whole file to `.corrupt` and returns the default. Renaming `SyncMode.BACKUP_ONLY` (it looks like a safe refactor), or installing an older APK after a new constant was persisted, gives these results:
  - **settings.json:** resets to defaults: sign-in, watched emulators and folders are lost.
  - **records.json:** resets in two-way mode. `TwoWayPlanner` then sees `synced == null` for every game, so every game with saves on both sides becomes a CONFLICT, and all upload records are gone.
  No test pins the serialized names.
- **Change:**
  - Add `@SerialName` to persisted enum constants.
  - Turn on `coerceInputValues = true` with defaults for enum fields, or an `UNKNOWN` fallback.
  - Add a golden-JSON test for `Settings` and `SyncRecords`.

### Silent failure review I8: A corrupt store silently falls back to defaults

- `core/store/JsonFileStore.kt:80-90,117-124`
- Scenario: `settings.json` doesn't parse, so `Settings()` is used: `backupStarted=false` and nothing watched. Background backups stop at once, and the app drops back to setup with no explanation. A corrupt `records.json` loses the sigil state and every record, so in two-way every game with a RomM save becomes a CONFLICT, with no explanation. The `.corrupt` file is never mentioned.
- Fix: when `setAside()` runs, keep a flag (or a notification) saying which store was reset, show it on Status, and for settings and records try a `.bak` from the previous successful write before falling back to defaults.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

JsonFileStore keeps <name>.bak with every write; a file that doesn't parse goes to <name>.corrupt and the backup takes its place, else the default is used and onReset is called (SyncGraph posts a STORE_RESET notification naming the file). coerceInputValues lets an unknown enum value fall back to the field's default. NotificationMode, SyncMode and Choice carry @SerialName with today's names. Tests: JsonFileStoreTest.unknownEnumValueLoads, damagedFileFallsBackToTheBackup, resetIsReported; SettingsTest.alphaOneSettingsLoad.

Records' answers use AnswersSerializer, which drops a choice this version doesn't know (the backup would hold the same value). Test: JsonFileStoreTest.unknownAnswerIsDroppedAndTheRestLoads.
