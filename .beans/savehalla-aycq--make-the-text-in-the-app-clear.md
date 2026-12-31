---
# savehalla-aycq
title: Make the text in the app clear
status: completed
type: task
priority: normal
created_at: 2026-12-31T10:13:37Z
updated_at: 2026-12-31T10:55:26Z
parent: savehalla-s4gj
---

The player couldn't tell what "The copies match. Matched by file." means: it says two separate things and doesn't explain either.

- [x] Give each text one subject, and say what it means for the player's saves
- [x] Use one word for each thing in the whole app
- [x] Remove references to the Games screen
- [x] Review the messages in core that the app shows, such as the reasons for a failed restore
- [x] Notifications and setup too
- [x] Update the docs and the screenshots that quote the old text


## Words

| Thing | Use | Don't use |
|-------|-----|-----------|
| A save in RomM that isn't the newest | older save | version, previous version |
| A save that SaveHalla kept on the device before it replaced it | backup | copy, safety copy, save backup |
| The part with root that reads the saves | root helper | helper alone |
| Send and get saves | sync | upload, where both ways are meant |
| An emulator that SaveHalla looks after | turned on | watched |

## Changes

| Now | New |
|-----|-----|
| The copies match. | Your latest save is in RomM. |
| Matched by file | How SaveHalla found this game in RomM: Both have the same game file. |
| Matched by game ID %s | ...: Both have the same game ID (%s). |
| Matched by name | ...: Both have the same name. |
| Matched by your answer | ...: You picked it. |
| Versions / Versions of %s | Older saves / Older saves of %s |
| Two-way sync, Backup (on a row of a save) | Say which device it's from, and leave the slot out |
| Save backups on this device | Backups on this device |
| Saves that SaveHalla replaced here. Settings says how long it keeps them. | SaveHalla made these before it replaced a save. You choose in Settings how long it keeps them. |
| This version goes to RomM as the newest save. SaveHalla makes a backup of your current save first. | It replaces the save on this device and becomes the newest save in RomM. SaveHalla backs up your current save first, so you can undo this. |
| This copy hasn't reached RomM yet. | Your latest save isn't in RomM yet. |
| This emulator's last changes haven't been synced yet. | Your latest save is waiting to sync. |
| In-game save from %s %s. | Saved with %s %s. |
| Save states in slots %s. | Save states: slots %s. (a line of its own) |
| No copy | No save |
| The helper isn't running, so closed games aren't uploaded. | The root helper stopped, so SaveHalla can't back up your saves. |
| Close a game in a watched emulator and its saves go to RomM. | Play a game, then close it. Its save goes to RomM. |
| Games says why. | Choose Not backed up to see why. |
| Another file is the same RomM game, pick one | 2 of your files are the same RomM game, pick one |
| Keep previous versions | Older saves to keep |
| RomM keeps the last %d saves of each game per slot. In Back up only, each device has its own slot. | RomM keeps the last %d saves of each game. In Back up only, it keeps that many for each device. |
| Needs you (notification channel) | Questions and problems |

- [x] The confirmation for a backup keeps its line about a shared memory card
- [x] Check the rest of the messages in core

## Summary of Changes

The changes in the table are in the app, with the messages in core, setup and the notifications.
