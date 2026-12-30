---
# savehalla-0y1p
title: RetroArch saves are missed when RetroArch cannot use its save folder
status: completed
type: bug
priority: high
created_at: 2026-12-30T17:45:14Z
updated_at: 2026-12-30T18:58:37Z
parent: savehalla-oj4d
---

If RetroArch cannot open the folder in `savefile_directory`, it ignores the setting and uses its default folder. It does not change `retroarch.cfg`. SaveHalla looks only in the folder that the setting names, so it finds no save. The sync succeeds and SaveHalla shows no message.

This occurs when RetroArch loses its permission for a `saf://` folder, for example after a move to a new device or a restore from a backup. It also occurs when the SD card is not in the device. The settings for states and system files have the same rule.

Source: RetroArch configuration.c, `path_is_directory(tmp_str)` before `dir_set(RARCH_DIR_SAVEFILE, tmp_str)`.

On the Thor, the settings named a folder on the SD card. RetroArch 1.22.2 put the save in `/storage/emulated/0/RetroArch/saves/mGBA`.

## Tasks

- [x] A test with a `saf://` save folder that RetroArch cannot use, and saves in the default folder
- [x] Find the folder that RetroArch really uses, also for states and system files
- [x] If both folders have a save of one game, do not choose in silence
- [x] Tell the player that RetroArch cannot use its folder

## Summary of changes

The helper tells the app which folders Android lets an emulator open (protocol 9). For saves and states, SaveHalla uses RetroArch's default folder if RetroArch cannot open the folder in its settings, and tells the player on the Status screen. RetroArch does not do this check for its system folder, so SaveHalla does not change that one. If a save is then in a different folder than at the last sync, the two-way sync asks the player, as it did before.
