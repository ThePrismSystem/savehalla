---
# savehalla-3ijn
title: A sync that runs continues after its emulator is turned off
status: completed
type: bug
priority: normal
created_at: 2026-12-30T18:09:52Z
updated_at: 2026-12-30T19:20:43Z
parent: savehalla-oj4d
---

The sync of an emulator looks at the emulator's switch only when the sync starts. If the player turns the emulator off during the sync, the sync continues. BackupRunner.run does not look at the switch before the uploads, so SaveHalla can upload saves of an emulator that is off. On the Thor, the syncs of three Switch emulators continued for minutes after they were turned off.

## Tasks

- [x] Stop the sync of an emulator when the player turns it off
- [x] Look at the switch again before each upload
- [x] Unit tests

## Summary of changes

A sync looks at the switch again before each upload and before each write to the device, and stops when the emulator is off. It does not stop in the middle of a scan.
