# A folder for SaveHalla's settings and save backups

Bean: savehalla-nenh. Release: 0.1.0-alpha.8.

## Why

SaveHalla keeps everything in its private folder. Only root can open that folder, and an uninstall or a
device reset deletes it. Players want to back up their settings and save backups, and to restore them
after a reset.

## Goals

- The first start explains the private folder and offers a folder of the player's choice.
- After a reset, the player picks the same folder and gets the settings and save backups back.
- Settings can change the choice later.

Not a goal: running from the chosen folder, or moving the RomM sign-in to another device. Its key never
leaves the Android Keystore, so the player signs in again.

## Approaches

1. Run from the chosen folder. Simple, but each app with storage access could then edit files that
   SaveHalla trusts. A changed server address would send the RomM sign-in to another server. A changed
   record could steer the root helper. A missing SD card would stop SaveHalla.
2. Keep the working files private and copy them to the chosen folder after each change. **Chosen by the
   user on 2026-12-30.** SaveHalla reads the folder only when the player restores from it.
3. Manual export and import. Players forget to export.

## What goes in the folder

| In the folder | Private only |
| --- | --- |
| `settings.json`, `answers.json`, `records.json`, `library.json`, `catalog.json`, `uploads.json` | RomM sign-in |
| `safety/`: the save backups | Waiting uploads, open questions, refresh times, the job queue, temporary files |
| `savehalla.json`: marks the folder, with its format version | The chosen folder's path |

SaveHalla uses the picked folder itself when it is empty or already has the marker. Otherwise it makes a
`SaveHalla` folder in it, so its files never mix with others.

## Save backups

- A backup is made in the private folder, as now. It stays there while the restore it protects is not
  complete. So a put-back never depends on files another app can change, or on a card that is out.
- Complete backups then move to the chosen folder. When the folder is not there, they wait.
- The Versions screen lists the backups of both places.
- SaveHalla notes the hash of each manifest it moves, privately. A backup whose manifest still matches
  restores as before. One that does not match, or that is from before a reset, restores only files that
  are the game's own by name, below the emulator's save folder of today. All others are refused.
- The files are checked against the hashes in the manifest before a restore, as now.
- 30 days stays the default. A new choice keeps backups forever. Pruning deletes only folders with
  SaveHalla's name pattern and a manifest.

## Restore after a reset

The first setup step finds the marker in the picked folder. It shows the server address, the device name
and the number of backups, then offers Restore or Start fresh.

- Restore reads the settings and answers. It drops the sign-in state, so the player signs in again, and
  setup continues with the rest filled in. The chosen folder is always the one just picked, never one
  named in the file.
- Records come back without their sync base, paths, open questions and put-backs. When a save differs
  from RomM's, SaveHalla then asks which one to keep. An old base could upload an old save over a newer
  one.
- Start fresh keeps the backups and renames the old `settings.json` to `settings.old.json`.
- A damaged file counts as not there.

## Screens

- Setup, first step: "Where should SaveHalla keep its settings and save backups?" with Keep them private
  and Choose a folder. Choosing asks for All files access first when it is off. The text says that other
  apps can read the folder.
- Settings: the folder now used, Change folder, Keep private, and how long to keep backups. A change
  copies the files first and removes them from the old place after that.
- Existing installs stay private and are not asked.
- When the folder is not there, Settings and Status say so.

## Tests

Core tests cover the folder choice, the copy after a change, moving and listing backups, restoring
trusted and changed backups, a missing folder, pruning, and what a restore of settings drops. A device
test covers the setup step.
