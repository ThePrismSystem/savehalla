---
# savehalla-3ijn
title: A sync that runs continues after its emulator is turned off
status: todo
type: bug
priority: normal
created_at: 2026-12-30T18:09:52Z
updated_at: 2026-12-30T18:09:52Z
parent: savehalla-oj4d
---

The sync of an emulator looks at the emulator's switch only when the sync starts. If the player turns the emulator off during the sync, the sync continues. BackupRunner.run does not look at the switch before the uploads, so SaveHalla can upload saves of an emulator that is off. On the Thor, the syncs of three Switch emulators continued for minutes after they were turned off.

## Tasks

- [ ] Stop the sync of an emulator when the player turns it off
- [ ] Look at the switch again before each upload
- [ ] Unit test
