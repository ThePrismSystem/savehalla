---
# savehalla-ysfk
title: Owner and SELinux label failures on written saves are only logged
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T17:11:11Z
parent: savehalla-i33f
---

The emulator may then be unable to read the save it was given, and nobody is told.

PR 2: Security and the root helper. Found by: Silent failure review (silent-failures I10).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I10: Owner and SELinux label failures on written saves are only logged inside the helper

- `app/helper/OsFileOwnership.kt:216-225`
- Scenario: on /data, `fchown`/`fchmod`/`setxattr` fails (for example, the root domain may not relabel to the app's MLS categories). The file is still written, as root or with the wrong label. The app records a successful pull, and the emulator then can't open the restored save and may start a fresh one that is uploaded later.
- Fix: ignore the errors only on volumes without owners (FAT/exFAT under `/mnt/media_rw`, EPERM/ENOTSUP). Elsewhere, fail the write with a Failure so `PullRunner` puts the safety copy back and records the error.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

OsFileOwnership throws instead of logging: OwnerUnsupported for EPERM, ENOTSUP or EOPNOTSUPP, an IOException for anything else; a missing label (ENODATA) is still skipped. HelperFileWriter removes the part, or a folder it made, and fails the write, except for OwnerUnsupported on a volume marked ownerless (Volume.defaults marks SD cards under /mnt/media_rw; PathPolicy.ownerless). Tests: HelperRequestHandlerTest.ownerFailureFailsTheWrite, fatVolumesSkipTheOwner.
