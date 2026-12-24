---
# savehalla-8bof
title: An upload RomM accepted but whose answer can't be read is uploaded again
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:38:22Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Silent failure review (silent-failures M7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M7: Silent failure review

`core/romm/RommHttp.kt:105-110` via `BackupRunner.kt:114-118`: an upload RomM accepted (2xx) whose body can't be parsed is recorded as "RomM answered 200 …". The record isn't updated, so the save is uploaded again, and in two-way it shows a spurious conflict with its own upload.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

When RomM answers a save upload with success but a body SaveHalla can't read (RommException.unreadableAnswer), RommClient.uploadSave lists the slot and returns the newest save this device made, so the record is updated; with none, the error stands. Matched by origin device, not hash: RomM keeps its own content hash and doesn't show the one the device sent. States are left as they were. Tests: RommClientTest.acceptedUploadWithAnUnreadableAnswerIsFoundInTheSlot, unreadableAnswerWithNothingFromThisDeviceStaysAnError.
