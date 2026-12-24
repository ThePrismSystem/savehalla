---
# savehalla-1v80
title: Sign-out leaves the game upload job calling RomM
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:11:05Z
parent: savehalla-9d3c
---

Sign-in state is four loose settings fields and each consumer decides signed in its own way. A single account type fixes the upload job and the other places that decide it for themselves.

PR 4: Background work, sign-in and stored state. Found by: Type design review (types 1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review 1: Sign-in state is four loose Settings fields, and each consumer decides "signed in" its own way

- **Where:** `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/settings/Settings.kt:8-31` (`serverUrl`, `deviceId`, `signedOut`, `scopes`, plus the token in `TokenVault`)
- **Risk:** `AccountRepository.signOut()` (`android/app/src/main/kotlin/io/github/theprismsystem/savehalla/account/AccountRepository.kt:38-41`) sets `deviceId = null, signedOut = false`. It keeps `serverUrl`, `uploadGames` and `scopes`, and nothing cancels `UploadGamesWorker`. That worker's gate (`android/app/src/main/kotlin/io/github/theprismsystem/savehalla/work/UploadGamesWorker.kt:36`) is `!uploadGames || signedOut || client == null`. `graph.romm()` only needs `serverUrl`, so after an explicit sign-out the 12-hourly job keeps running with no token. RomM answers 401, the worker returns `Result.retry()`, and this repeats indefinitely. The checks disagree in other places too:
  - `SetupViewModel.kt:78` uses `deviceId != null && !signedOut`.
  - `Settings.backsUp` also requires `backupStarted`.
  - `VersionsViewModel.kt:85` checks only `deviceId`. A refused token then shows "Unreachable" where "Sign in again" belongs.
  - `SettingsViewModel.kt:58` checks only `deviceId`.
- **Change:** Model the state as `sealed interface Account { SignedOut(server: String?); SignedIn(server, deviceId, scopes); TokenRefused(server, deviceId) }` (serialized polymorphically, or as a nested object with a migration). Expose one `Settings.signedIn: SignedIn?`. At minimum, gate `UploadGamesWorker` on `deviceId != null` and cancel it in `signOut()`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Settings.account (sealed Account: SignedOut, SignedIn, TokenRefused) and Settings.signedIn are the one place that decides sign-in; backsUp, BackupRunner, PullRunner, EmulatorSync, UploadGamesWorker, SetupViewModel, SettingsViewModel, VersionsViewModel and the status input use it. Signing out cancels UploadGamesWorker (AccountRepository onSignOut). Versions shows 'sign in again' for a refused token and marks the account on a 401. The stored fields stay as they are, so alpha.1 settings load unchanged (SettingsTest.alphaOneSettingsLoad). Tests: SettingsTest.alphaOneSignInBecomesAnAccount, AccountRepositoryTest.signOutCancelsGameUploads, VersionsScreenDeviceTest.refusedSignInSaysToSignInAgain.
