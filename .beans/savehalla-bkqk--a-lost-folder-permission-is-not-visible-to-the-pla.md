---
# savehalla-bkqk
title: A lost folder permission is not visible to the player
status: completed
type: bug
priority: normal
created_at: 2026-12-30T18:47:44Z
updated_at: 2026-12-30T18:58:37Z
parent: savehalla-oj4d
---

After the user moved to a new Thor, Android did not keep the folder permissions of the emulators. RetroArch then used its default folders in shared storage without a message. PPSSPP Duo showed its first setup again. SaveHalla read the old folder from the settings file, found no new saves there, and showed no problem. RetroArch is also described in savehalla-0y1p.

## Tasks

- [x] Find out if the app that owns the setting still has permission for the folder (dumpsys uri permissions, or the grants file that the helper can read)
- [x] If it does not, tell the player to choose the folder again in the emulator
- [x] Device test

## Summary of changes

Each sync compares the folder in the settings of the emulator with the folders that Android lets it open (dumpsys activity permissions, through the helper). If the permission is gone, the Status screen tells the player to choose the folder again. An app with access to all files does not need the permission, so SaveHalla says nothing then.
