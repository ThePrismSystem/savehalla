---
# savehalla-d37u
title: Two identical devices share a backup slot
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:31:14Z
parent: savehalla-9d3c
---

Slots are named after the device name, which defaults to the model, so RomM's version cleanup on one device deletes the other's backups.

PR 4: Background work, sign-in and stored state. Found by: Core code review (code-core 9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 9: Backup-only slots are named after the device name, which defaults to the model, so identical devices share a slot and autocleanup deletes the other's backups

`core/settings/Settings.kt:46`

`uploadSlot` uses `deviceName ?: deviceId`, and the app sets `deviceName` from `Global.DEVICE_NAME ?: Build.MODEL` ("AYN Thor" by default). Two Thors in backup-only mode upload to the same slot with `overwrite = true` and `autocleanup_limit = keepVersions`. RomM's cleanup then drops device B's versions as device A keeps uploading. This breaks the documented promise that "a backup never replaces a save another device made", and the Versions list mixes both devices' saves.
Fix: make the slot unique, for example `"$deviceName (${deviceId.take(8)})"` or the device ID alone, and keep the name for display.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Backup-only slots are '<device name> (<first 8 of the device ID>)' (the device ID alone without a name). Settings.versionSlots adds the old name-only slot in backup only, and Versions.list reads every slot, so alpha.1 backups stay listed; the Status versions count uses it too. Tests: SettingsTest.uploadSlotIncludesTheDeviceId, VersionsTest.listsTheOldSlotToo; EndToEndDeviceTest looks up the new slot.
