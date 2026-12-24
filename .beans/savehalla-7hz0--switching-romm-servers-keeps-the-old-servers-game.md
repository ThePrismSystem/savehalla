---
# savehalla-7hz0
title: Switching RomM servers keeps the old server's game list, answers and records
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:30:31Z
parent: savehalla-xcni
---

For up to a day uploads use the old server's ROM IDs, and old which-game answers can point at a different game for good.

PR 1: Stop silent data problems. Found by: Test coverage review (tests C2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review C2: Switching RomM servers keeps the old server's state. No test covers this.

- Code: `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/account/AccountRepository.kt:15` (`signIn`) and `:38` (`signOut`) only change settings and the token. `catalog.json`, `refresh-times.json` (`catalogMs`), `answers.json` (path to romId) and `records.json` (romIds, sigilState, conflicts, answers) all survive. `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/EmulatorSync.kt:445` refreshes the catalog only once a day has passed.
- The bug it lets through: for up to 24 hours after signing in to server B, matching runs against server A's cached catalog, so saves upload with A's `rom_id`. That is a 404, or another game's saves on B. Old "Which game" answers keep pointing at A's IDs forever (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/match/Matcher.kt:39` only ignores IDs B lacks, not IDs that now name a different game). In backup-only mode, games already backed up are not sent to B until their saves change (see I2).
- Test to add: an `AccountRepositoryTest` or `EmulatorSyncTest` case. Sign in to A, sync, sign out, sign in to B with a different catalog. The first sync on B must refresh the catalog, ignore A's answers and upload every game with B's IDs.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

AccountRepository calls onNewServer when the server URL differs from the last one (trailing slash ignored). SyncGraph passes a callback that runs SyncStores.forgetServer (catalog, its refresh time, which-game answers, and SyncRecords down to saveRoots, profileChoices and noCore) and empties pending answers, waiting uploads and game upload records. Tests: AccountRepositoryTest.signingInToAnotherServerClearsItsData, EmulatorSyncTest.firstSyncOnANewServerUsesItsIds (each part of forgetServer checked by removing it).
