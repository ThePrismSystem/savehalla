---
# savehalla-zzax
title: Token storage errors read as signed out, and a corrupt first byte crashes
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:51:52Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: App code review, Silent failure review, Test coverage review (code-app S9, tests S3, silent-failures M8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S9: `P/account/TokenVault.kt:52`

A corrupt first byte (≥ 0x80) throws `NegativeArraySizeException`, which isn't caught, so every RomM call fails with a crash. Fix: validate the IV length (12) or catch it.

### Test coverage review S3: Test coverage review

`TokenVault.load` (`android/app/src/main/kotlin/io/github/theprismsystem/savehalla/account/TokenVault.kt:52`): a damaged `token.bin` whose first byte is 0x80 or higher gives a negative IV length and an uncaught `NegativeArraySizeException`. Every RomM call reads the token, so this would crash them all. `TokenVaultDeviceTest` only covers the round trip and `clear`.

### Silent failure review M8: Silent failure review

`app/account/TokenVault.kt:57-61`: any keystore error returns a null token. The request goes out unauthenticated, gets a 401, and the player is signed out after a transient keystore failure.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

TokenVault checks the file's layout (length byte 12, the IV, then the ciphertext): a damaged file or one sealed with a lost key reads as no token, so the player signs in again. Other keystore errors are IOExceptions, which a sync run retries instead of signing out. Tests: TokenVaultDeviceTest.damagedTokenFileReadsAsNoToken, keystoreErrorIsAnErrorToRetry.
