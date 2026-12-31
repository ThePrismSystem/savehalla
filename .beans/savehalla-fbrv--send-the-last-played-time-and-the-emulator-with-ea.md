---
# savehalla-fbrv
title: Send the last played time and the emulator with each upload
status: completed
type: feature
priority: normal
created_at: 2026-12-31T03:55:13Z
updated_at: 2026-12-31T19:36:52Z
parent: savehalla-13q6
---

When a save from a different device differs, SaveHalla can show only the time RomM received it. If each upload also carried the last played time and the emulator, for example as a RomM label, the question could show the real date for saves from all devices.

## Summary of Changes

Each upload gets a RomM label such as "Played 2026-12-31 17:05 UTC in Azahar". The question about two saves, the launch popup and the list of older saves show that time, the emulator and the device. A failure to set the label does not stop the upload.
