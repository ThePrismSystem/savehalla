# How SaveHalla works

SaveHalla is two programs: the app you see, and a helper that runs as root. The app
does everything except read and write the emulators' folders, which other apps can't
open. The helper does only that, and only for the app.

## From closing a game to RomM

1. You close a game. The helper sees the emulator go: its last process died, or it
   has been in the background for 30 seconds.
2. The helper tells the app, waking it if it isn't running.
3. The app finds the emulator's save folder, then reads the saves and save states
   through the helper. For memory card saves it uses
   [argosy-sigil](#argosy-sigil), which knows each emulator's layout.
4. It works out which game each save belongs to (see below) and uploads what changed
   since the last upload.
5. If RomM can't be reached, the upload waits and SaveHalla tries again later. A check
   every 6 hours catches anything missed.

## Two-way sync

You pick a mode during setup and can change it in Settings. Back up only, the default,
sends saves to RomM and never changes them on the device. Two-way sync also brings
newer saves from RomM back. In two-way sync every device uploads a game's save to the
same slot in RomM, named `autosave`, where Back up only uses a slot named after the
device.

### After you close a game

SaveHalla uploads what changed, then looks in RomM for saves and save states of that
emulator's games. One that is newer in RomM, and that hasn't changed on the device
since the last sync, is copied to the device. Nothing is written while the emulator
runs: if you start it again first, the rest waits until it closes. The check every 6
hours does the same.

### When you start a game

The helper pauses the emulator as it starts, before it can load a save, and tells
SaveHalla. If SaveHalla doesn't answer within 3 seconds, the emulator goes on. Then
SaveHalla asks RomM, for at most 2 seconds, whether it has a newer save for any of the
emulator's games. If it doesn't, or doesn't answer in time, the emulator goes on.

When RomM has a newer save, a popup over the emulator says so. Press A for Use RomM's
or B for Keep this one. The emulator goes on once you answer, or after 45 seconds
without one. Then it starts with the device's save, and the choice waits on the Status
screen. A save that came from RomM counts as synced, so closing the game without
saving doesn't upload it again. The popup needs permission to draw over other apps, which the helper
turns on the first time it's needed.

Only saves are checked at launch. Newer save states come after you close the game.

### Safety copies

Before SaveHalla writes a save from RomM, it copies the device's files for that save to
its private folder. If the write fails, it puts them back. It deletes the copies after
30 days.

### Conflicts

When a save changed on the device and in RomM since they last matched, SaveHalla
doesn't choose. The game shows on the Status screen as "Both saves changed", and a
notification says so. The choice shows when each save was made and on which device:
press A to keep RomM's, B to keep this device's, or X to decide later. The same
happens when RomM refuses an upload because another device saved to the slot first.
The save you don't keep isn't lost: SaveHalla keeps a copy for 30 days, and RomM keeps
older versions.

## The helper

The helper is a Java process that runs from SaveHalla's own APK with `app_process`,
as root, under the name `savehalla-helper`. It listens on an abstract local socket
named after the app's package.

- It accepts a connection only when the other end runs as SaveHalla's user ID, which
  it reads from the socket's peer credentials. Any other app is refused.
- The app, in turn, only talks to a helper that runs as root, and only to one of its
  own version. After an update, the app stops the old helper and starts a new one.
- The helper can list folders, read file details, read files and small text files,
  report when emulators start and close, and stop. For two-way sync it can also write
  and delete files, pause an emulator as it starts and let it go on, and let SaveHalla
  draw over other apps.
- It writes a file whole: the new bytes go to a file beside it, which replaces the old
  one once it's complete, so an interrupted write leaves the old file, and the file
  beside it is deleted when SaveHalla disconnects. The new file gets the owner of the
  file it replaces, or of its folder.
- The emulator owns the folders it writes to, so the helper never follows a symlink
  there: it makes the new file itself, sets its owner through the open file, and
  refuses a path that passes through a symlink below the emulator's folder.
- It reads and writes only inside the folders of the emulator packages the app names when it
  connects: each one's private folder and its `Android/data` folder on every storage
  volume. It resolves symlinks and `..` before checking, so
  a path can't lead out of those folders.
- To see emulators start and close, it follows the system event log
  (`logcat -b events`) and checks `/proc` every 2 seconds.

### Starting it

SaveHalla starts the helper with what the device has:

- su, through [libsu](https://github.com/topjohnwu/libsu), for Magisk, KernelSU and
  APatch. Your root manager asks whether to allow SaveHalla.
- The Thor's root service, which the AYN Thor's firmware provides to run commands as
  root.

With Start at boot on, SaveHalla starts the helper again after each restart. If it
stops, the Status screen and the notification say so, with a button to start it.

## Which game a file is

SaveHalla scans the game folders you add and matches each game with RomM:

1. By file: the same hash as a file in RomM. A file over 256 MB is hashed only when its
   game ID doesn't settle the match.
2. By game ID: the ID read from the game's header, such as `GSHE01` for a GameCube
   disc, against RomM's games for that system.
3. When more than one RomM game fits, SaveHalla asks "Which game is this?" and keeps
   your answer. You can also say the game isn't in RomM; its saves then stay on the
   device.

Saves are matched to games by the IDs in their file names or headers, and save states
by the name the emulator gives them.

## What SaveHalla sends to RomM

- At sign-in: a hash of Android's ID for SaveHalla on this device (so a reinstall is
  still the same device in RomM), the device's name, the app's name and version, and
  the permissions it asks for (`me.read`, `roms.read`, `platforms.read`,
  `assets.read`, `assets.write`, `devices.read`, `devices.write`).
- To match games: requests for the list of systems and of games with their files.
- For each upload: the save or save state file, the RomM game it belongs to, the
  emulator and its version, this device's ID, and for saves a slot named after the
  device, or `autosave` in two-way sync, and the file's hash. With "Keep previous
  versions" on, RomM deletes versions past the number you picked.

- In two-way sync: requests for a game's saves and save states, their files, and the
  name of the device that made a save.

It never uploads your game files.

## What stays on the device

- The RomM token, encrypted with a key in the Android Keystore.
- The list of games, matches and uploads, in the app's private folder.
- Copies of the saves two-way sync replaced, for 30 days.
- Logs leave out the RomM address and the token.

## argosy-sigil

[argosy-sigil](../android/app/src/main/assets/licenses/sigil-LICENSE.txt) identifies
game files and finds and copies emulator saves. SaveHalla ships version 2.0.0
unmodified, and `scripts/verify-sigil.sh` checks its SHA-256.
