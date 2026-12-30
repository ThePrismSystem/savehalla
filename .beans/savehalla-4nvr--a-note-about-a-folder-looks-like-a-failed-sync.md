---
# savehalla-4nvr
title: A note about a folder looks like a failed sync
status: completed
type: bug
priority: normal
created_at: 2026-12-30T21:24:16Z
updated_at: 2026-12-30T21:44:44Z
parent: savehalla-oj4d
---

RetroArch cannot open its save folder on the Thor, and SaveHalla uses the default folder. The saves sync, but the Status screen says "One sync failed. SaveHalla will try again." above the note.

## Tasks

- [x] Say in the headline that an emulator needs attention, when its sync was successful

## Summary of Changes

EmulatorError has a field that says if the run finished. Such a note has its own headline and notification title, and does not count as a failed sync.
