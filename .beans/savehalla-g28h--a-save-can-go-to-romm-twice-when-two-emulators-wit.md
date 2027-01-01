---
# savehalla-g28h
title: A save can go to RomM twice when two emulators with the same save sync at once
status: in-progress
type: bug
priority: low
created_at: 2027-01-01T02:52:13Z
updated_at: 2027-01-01T06:35:09Z
parent: savehalla-ps7n
---

With "Keep the saves the same", a copy made before the source's own sync ends makes both emulators upload the same save, each to its own slot. It is harmless, but uses one of the kept versions. Seen in aCloseGivesTheSaveToTheOtherEmulator when the game closes twice within 9 seconds.
