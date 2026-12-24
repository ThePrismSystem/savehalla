---
# savehalla-6u2d
title: Settings writes run on the UI thread
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:46:14Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: App code review (code-app S6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S6: Main-thread disk I/O

`JsonFileStore.update` (read, write, fsync, rename) runs on the UI thread in:
  - `P/ui/settings/SettingsViewModel.kt:73-76`
  - `P/ui/emulators/EmulatorsViewModel.kt:65-81`
  - `P/ui/setup/SetupViewModel.kt:123-159`
  - `P/MainActivity.kt:42` and `P/start/BootReceiver.kt:18-28` read settings on the main thread.
  - `P/SaveHallaApp.kt:11` builds `SyncGraph`, which parses every definition, on the main thread at each process start, including the cold start that must acknowledge a hold within 3 s.

  Fix: move these to `Dispatchers.IO`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Settings, Emulators and Setup view models write the stores in viewModelScope on Dispatchers.IO, with the follow-up work (worker starts, the status service) after the write. MainActivity starts the status service off the main thread, and BootReceiver reads the settings in goAsync on Dispatchers.IO. Test: SettingsViewModelDeviceTest.settingChangesWriteOffTheMainThread (StrictMode disk-write detection on the main thread).
