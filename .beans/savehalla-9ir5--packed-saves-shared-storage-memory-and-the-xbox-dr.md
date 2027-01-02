---
# savehalla-9ir5
title: 'Packed saves: shared storage, memory and the Xbox drive'
status: completed
type: bug
priority: normal
created_at: 2027-01-01T22:20:17Z
updated_at: 2027-01-01T22:24:36Z
parent: savehalla-yugg
---

- [x] 2: PICO-8, ScummVM and X1 BOX in shared storage
- [x] 13: a first restore to the drive that was cut off is forgotten
- [x] 14: large folder saves are held whole in memory
- [x] 15: test writes to a qcow2 image
- [x] 35: one unreadable file stops the whole emulator
- [x] 37: X1 BOX copies after the image was added or removed
- [x] 38: folder names that differ only in capitals
- [x] 39: temporary files after a kill
- [x] 43: packed rules in two places
- [x] Cleanup 2 and 12

## Summary of Changes

Each packed file is reached by where it really is, so saves in shared storage work. Units are packed, hashed and
restored as streams. A restore to an Xbox drive that had no save before tells the player when it stopped partway, and
sigil's note of it is kept. Copies of the other kind of drive are refused. Writes to a growing qcow2 image are tested on
a device and needed no fix. Temporary files of killed work go after a day.
