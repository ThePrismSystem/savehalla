---
# savehalla-kb8w
title: An emulator that you turn on does not sync until it closes
status: completed
type: bug
created_at: 2026-12-30T23:44:42Z
updated_at: 2026-12-30T23:44:42Z
parent: savehalla-oj4d
---

Found on the Thor with 0.1.0-alpha.6. After setup, WatermelonDS was turned on in the Emulators screen. Its save stayed on the device only, until the emulator closed. The check every 6 hours also finds it. Setup syncs all emulators immediately, so a player can think that these saves are in RomM too.

A sync did start if the helper was new to the app, which hid the problem.

- [x] Device test with a helper that the app knows
- [x] Queue a check of the emulator when it is turned on

## Summary of Changes

EmulatorsViewModel.watch queues a check of the emulator. The check does nothing while the emulator runs.
