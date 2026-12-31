---
# savehalla-3eug
title: Test 0.1.0-alpha.5 on the Thor
status: completed
type: task
priority: normal
created_at: 2026-12-30T19:53:37Z
updated_at: 2026-12-31T00:55:28Z
parent: savehalla-oj4d
---

The user asked for a final round of tests on the AYN Thor after 0.1.0-alpha.5 is published.

## Tasks

- [x] Back up the saves on the Thor again, and check that no game runs
- [x] Install the published APK over 0.1.0-alpha.4 and check that the settings stay
- [x] Test each fix of this release on the device
- [x] Test the main functions again: setup, both sync modes, the launch popup, conflicts, Versions, game uploads, notifications
- [x] Sync a save of each installed emulator that is not a RomM version and that has files of its own
- [x] Remove all test data and compare the saves with the backup
- [x] File each new problem as a bean

## Summary of Changes

The test found savehalla-oose, savehalla-s0vw, savehalla-4nvr and savehalla-5gqc, which 0.1.0-alpha.6 fixes. The test of alpha.6 found savehalla-viqv and savehalla-kb8w, which 0.1.0-alpha.7 fixes.

DuckStation, Cemu, XenDroid and WatermelonDS were tested on the Thor for the first time.

Not tested:

- hakuX, aPS3e and Vita3K. They are installed but not set up on the Thor.
- A real restart for Start at boot. The helper started after a BOOT_COMPLETED broadcast.
