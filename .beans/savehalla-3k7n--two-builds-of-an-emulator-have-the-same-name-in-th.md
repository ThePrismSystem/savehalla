---
# savehalla-3k7n
title: Two builds of an emulator have the same name in the list
status: completed
type: bug
priority: normal
created_at: 2026-12-30T18:42:12Z
updated_at: 2026-12-30T18:42:12Z
parent: savehalla-oj4d
---

The Emulators screen shows the name of the emulator family. With NetherSX2 and ARMSX2 installed, two rows say 'NetherSX2 and ARMSX2'. With Dolphin and Dolphin CS installed, two rows say 'Dolphin'. The player cannot know which switch is for which app. A new row also shows the number of games that the other build has saves for, before the new app has started for the first time.

## Tasks

- [x] Show the name of the installed app, and the family name only if it helps
- [x] Count the games of each app on its own, and show no number before the first look

## Summary of changes

If two apps of one emulator are installed, each has its own name from Android. The count is per app, and there is no number before SaveHalla has found the app's save folder.
