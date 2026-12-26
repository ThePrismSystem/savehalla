# How SaveHalla works

SaveHalla is two programs: the app you see, and a helper that runs as root. The app
does everything except read and write the emulators' own folders, which other apps can't
open. The helper does only that, and only for the app. Saves in shared storage, such as
Azahar's, WatermelonDS's or those in a folder you picked in an emulator, the app reads and
writes itself.

## From closing a game to RomM

1. You close a game. The helper sees the emulator go: its last process died, or it
   has been in the background for 30 seconds.
2. The helper tells the app, waking it if it isn't running.
3. The app finds the emulator's save folder, and any folders its settings move saves
   to, then reads the saves and save states through the helper. For memory card saves it uses
   [argosy-sigil](#argosy-sigil), which knows each emulator's layout. When one card
   holds several games, sigil takes just that game's save off it.
4. It works out which game each save belongs to (see below) and uploads what changed
   since the last upload.
5. If RomM can't be reached, the upload waits and SaveHalla tries again later. A check
   every 6 hours catches anything missed.

If SaveHalla can't read a settings file that says where the saves are, or the file names a
folder it can't reach, it stops and the Status screen says so. The emulator's default folder
could hold older saves, or none. When a setting that named the folder is gone, one sync stops
too, and the next uses the default folder, as the emulator does by then.

## Two-way sync

You pick a mode during setup and can change it in Settings. Back up only, the default,
sends saves to RomM and changes one on the device only when you restore an older version
yourself. Two-way sync also brings
newer saves from RomM back. In two-way sync every device uploads a game's save to the
same slot in RomM, named `autosave`, where Back up only uses a slot named after the
device.

Save states have no slots or versions in RomM. In both modes, the newest upload of a state
replaces the one before it, whichever device either came from.

### After you close a game

SaveHalla looks in RomM for saves and save states of that emulator's games, uploads what
changed only on the device, and copies to the device what changed only in RomM. One that
changed in both places is a conflict, described below. Before each copy SaveHalla checks
that the emulator isn't running. If you start it again, the rest waits until it closes;
a copy already under way finishes first. The check every 6 hours does the same.

If RomM's newest save is older than the one this device last synced, as after RomM is
restored from a backup, SaveHalla treats it as a conflict and asks.

Deleting a save doesn't sync. One deleted on the device comes back from RomM, and one
deleted in RomM is uploaded again.

### When you start a game

The helper pauses the emulator as it starts, before it can load a save, and tells
SaveHalla. If SaveHalla doesn't answer within 3 seconds, the emulator goes on. Then
SaveHalla asks RomM, for at most 2 seconds, whether it has a newer save for any of the
emulator's games. If it doesn't, or doesn't answer in time, the emulator goes on.

When RomM has a newer save, a popup over the emulator says so. Press A for Use RomM's
or B for Keep this one. The emulator goes on once you answer, or after 45 seconds
without one. The popup closes sooner if waiting longer would leave the download less
than 15 seconds of the helper's one-minute hold. Without an answer the emulator starts
with the device's save, and the choice waits on the Status screen until the next sync. By
then, a save that changed only in RomM comes down without asking. A choice also waits for a save that
failed to come down, with a notification. The popup needs permission to draw over other
apps, which the helper turns on the first time it's needed. If Android refuses, the
choice waits on the Status screen and a notification says RomM has a newer save.

RetroArch and WatermelonDS games get the same check, in the folder each game saves to.

Only saves are checked at launch. Newer save states come after you close the game.

### Safety copies

Before SaveHalla writes a save from RomM, it copies the device's files for that save to
its private folder. If the write fails, it puts them back and removes any files the write
added. If the app stops partway, the next sync does this before anything else. SaveHalla
deletes the copies after 30 days. Until then the Versions screen lists them, and can put
one back. Uninstalling SaveHalla or clearing its data deletes them too.

### Shared memory cards

Some emulators keep every game's saves on one memory card file. When RomM's newer save
goes onto such a card, sigil writes that game's save into the card on the device and
leaves the other games' saves as they were. If the card changed on the device since the
last sync, that's a conflict, as for any other save. A write that fails puts the whole
card back.

### Conflicts

When a save changed on the device and in RomM since they last matched, SaveHalla
doesn't choose. The game shows on the Status screen as "Both saves changed", and a
notification says so. The choice shows when each save was made and on which device:
press A to keep RomM's, B to keep this device's, or X to decide later. The same
happens when RomM refuses an upload because another device saved to the slot first.
If you keep RomM's save, SaveHalla keeps a copy of the device's for 30 days. If you keep
the device's, RomM keeps its own as an older version, up to your version limit. RomM has
no older versions of save states, so keeping the device's state replaces RomM's for good.
Your answer is about those two saves: if either changes before the next
sync, SaveHalla may ask again.

### Two files of one game

RomM keeps one line of saves per game. When two files on the device match the same RomM
game, such as a game and a hack of it, SaveHalla syncs the surest match: your own answer
first, then the file's hash, its game ID and its name. If two match equally well and
both have saves, neither syncs until you pick one on the Status screen.

Discs of one game kept as separate files, such as `Game (Disc 1).chd` and `Game (Disc 2).chd`,
sync as one game. If each disc has a save file of its own, as in RetroArch without a playlist,
the one written last syncs.

## Older versions

RomM keeps each upload as a version of the game's save, up to the number "Keep previous
versions" allows, which is 10 unless you change it. The limit counts per slot, so in Back up
only each device has its own. With No limit, RomM keeps up to its own limit, 50 per slot unless its
admin changed it. On the Games screen, tap a game RomM has, or press Y on it, to see the
versions in the slot this device uploads to (its own slot in Back up only, `autosave` in
two-way sync), newest first, with when and on which device each was made. If two emulators
play the game, the list has the saves of the one that synced it last.

Restore puts one back on the device. The emulator has to be closed. SaveHalla first
copies the current save to its safety folder, as two-way sync does, then writes the
version and uploads it, so it becomes the newest save in RomM and, in two-way sync,
reaches your other devices. A RetroArch game's version goes into its core's save folder,
and a WatermelonDS game's goes beside the game or into the folder picked in WatermelonDS.

Below RomM's versions, the screen lists the safety copies of that game on this device,
and Restore puts one back the same way. A copy of a memory card that games share brings
back the other games' saves on it too.

## The helper

The helper is a Java process that runs from SaveHalla's own APK with `app_process`,
as root, under the name `savehalla-helper`. It listens on an abstract local socket
named after the app's package.

- It accepts a connection only when the other end runs as SaveHalla's user ID, which
  it reads from the socket's peer credentials. Any other app is refused.
- The app, in turn, only talks to a helper that runs as root, and only to one of its
  own version. After an update, the app stops the old helper and starts a new one.
  When SaveHalla is uninstalled, the helper ends within a minute.
- The helper can list folders, read file details, read files and small text files,
  report when emulators start and close, and stop. For two-way sync and restores it
  can also write and delete files, pause an emulator as it starts and let it go on,
  and let SaveHalla draw over other apps. With the Run script as Root starter, it adds
  or removes its own line in the firmware's boot script.
- It writes a file whole: the new bytes go to a file beside it, which replaces the old
  one once it's complete, so an interrupted write leaves the old file, and the file
  beside it is deleted when SaveHalla disconnects. The new file gets the owner of the
  file it replaces, or of its folder. An Xbox save's files also get back the times they
  had when they were backed up.
- It reads and writes only inside the folders of the emulator package the app names when it
  connects: its private folder and its `Android/data` folder on every storage volume. The app
  connects anew for each emulator it syncs and names only that one.
- It resolves symlinks and `..` before checking a path, and refuses one that leads outside the
  emulator's folders. The emulator owns those folders and could swap a folder for a symlink after
  the check, so the helper then opens each folder on the way without following links. It makes a
  new file itself and sets its owner through the open file.
- To see emulators start and close, it follows the system event log
  (`logcat -b events`) and checks `/proc` every 2 seconds.

### Starting it

SaveHalla starts the helper with what the device has:

- su, through [libsu](https://github.com/topjohnwu/libsu), for Magisk, KernelSU and
  APatch. Your root manager asks whether to allow SaveHalla.
- The Thor's root service, which the AYN Thor's firmware provides to run commands as
  root.
- The firmware's Run script as Root menu, on handhelds that have one. SaveHalla writes
  `Download/SaveHalla/start-savehalla.sh`, one line that starts the helper the same
  way the other two do, and you pick that file in the menu. SaveHalla makes the file anew
  each time it needs you to start the helper, and deletes it once the helper runs. Another app
  with access to `Download` could still change the file before you pick it, and the menu runs
  it as root, so pick it right after SaveHalla asks for it.

With Start at boot on, SaveHalla starts the helper again after each restart. If it
stops, the Status screen says so and has a button to start it. The notification says so too,
and tapping it opens SaveHalla.

The Run script as Root menu has no hook at boot of its own. AYN's firmware runs
`/data/boot_start.sh` as root at boot, so with Start at boot on, the helper adds its
start line to that file, and takes it out when you turn Start at boot off. If the helper
isn't running then, the line stays until the helper next starts. SaveHalla leaves the file
alone unless root or Android itself owns it. The line names SaveHalla's installed APK file, which Android
deletes when the app is updated or uninstalled, so the line never runs anything else
as root. After an update, starting the helper once from the menu points the line at
the new APK. On a handheld without the file, the notification after a restart says
how to start the helper from the menu.

## Which game a file is

SaveHalla starts from the saves. It lists the game folders you add, and the game folders each watched
emulator's settings name, once a day and mostly without opening the files. When an emulator syncs, it opens the
files it needs to find the game of each save on the device and in RomM:

- RetroArch and WatermelonDS name a save after the game's file, so its name finds the game.
- Other emulators name a save after the game's ID, or keep it on a memory card. SaveHalla reads the IDs of that
  system's games, a small read for each, until every save has its game, and keeps what it read.
- For a RomM save that fits none of those games, it looks for the file by title, size, ID and then hash.

A renamed game whose only save is in RomM may not be found when its file has no ID and isn't the same size as
RomM's. It's found once it has a save on the device. Games installed inside an
emulator's own folder are read through the helper while that emulator syncs.

An answer you gave earlier to "Which game is this?" always counts first. Otherwise the
matching goes in this order:

1. By file: the same hash as a file in RomM, for a game on the same system. A file over 256 MB is hashed only when its
   game ID doesn't settle the match and RomM has a file that could be it by its size.
2. By game ID: the ID read from the game's header, such as `GSHE01` for a GameCube
   disc, against RomM's games for that system.
3. By name: the file's name against the names of RomM's games for that system,
   leaving out tags in brackets, punctuation, accents and "The". When both names give
   a region, the regions must agree, and so must the game IDs when both are known.
   The Games screen marks these "Matched by name".
4. When more than one RomM game fits, SaveHalla asks "Which game is this?" and keeps
   your answer. You can also say the game isn't in RomM; its saves then stay on the
   device.

Saves are matched to games by the IDs in their file names or headers, and save states
by the name the emulator gives them. So a game whose ID SaveHalla can't read from its file
can match a RomM game by file or by name, but its saves can't be backed up. The Games
screen says so. RetroArch and WatermelonDS name saves after the game's file, so there it
works without an ID.

## Games RomM doesn't have

With "Upload games RomM doesn't have" on, SaveHalla sends RomM the games with saves that it lacks, so
their saves can sync. Turning it on asks you to sign in again, because uploading needs
RomM's permission to add games. It runs on Wi-Fi or another unmetered network, twice a
day and when you turn it on.

- It uploads only games on the systems of the emulators you turned on, and only on systems
  RomM already has. A game on a system RomM lacks
  shows a note on the Games screen, and SaveHalla tries again once you add the system.
- It skips games you answered "Which game is this?" for, games kept as folders, games
  installed inside an emulator and multi-disc playlists. A cue or gdi sheet goes first,
  then its track files once RomM lists the game.
- After uploading, it asks RomM to scan that system, so the game shows up there, and
  looks again 15 minutes later. When RomM doesn't allow that scan, the Games screen says
  the game is uploaded and waits for RomM's next scan.
- When a game can't be uploaded, the Games screen says why. SaveHalla tries again on the
  next run, or once the file changes if RomM refused it.
- A notification shows while a game is sent, so Android lets a large one finish. An upload that is
  stopped starts over, after the other games.

## RetroArch

RetroArch can sync saves with RomM itself, through RomM's WebDAV address for
RetroArch. SaveHalla reads `retroarch.cfg`: when RetroArch's cloud sync points at the
same RomM server, SaveHalla leaves RetroArch alone, and the Emulators screen says so.
Otherwise it syncs RetroArch's saves and states for the systems sigil can sync; the
[emulators page](emulators.md#retroarch) has the details.

## Two screens

On a handheld with a second screen that apps can draw on, such as the AYN Thor, the
Status screen's column for the selected game moves to the second screen while the
Status screen is open: its two slots drawn large, its details and the button legend.
On a device with one screen, nothing changes.

## What SaveHalla sends to RomM

- At sign-in: a hash of Android's ID for SaveHalla on this device (so a reinstall is
  still the same device in RomM), the device's name, the app's name and version, and
  the permissions it asks for (`me.read`, `roms.read`, `platforms.read`,
  `assets.read`, `assets.write`, `devices.read`, `devices.write`, and with game
  uploads on, `roms.write` and `tasks.run`).
- To match games: requests for the list of systems, of games with their files, and of the
  saves and save states RomM has, which tell it the games that have some.
- For each upload: the save or save state file, the RomM game it belongs to, the
  emulator and its version, this device's ID, and for saves a slot named after the
  device, or `autosave` in two-way sync, and the file's hash. When "Keep previous
  versions" is set to a number, RomM deletes versions past that number.

- In two-way sync and for restores: requests for a game's saves and save states,
  their files, and the name of the device that made a save.
- With game uploads on: each game file RomM lacks, in 8 MiB parts, with the system it
  belongs to, then a request to scan that system.

It uploads game files only with "Upload games RomM doesn't have" on.

## What stays on the device

- The RomM token, encrypted with a key in the Android Keystore.
- The list of games, matches and uploads, in the app's private folder.
- Copies of the saves two-way sync and restores replaced, for 30 days.
- Logs leave out the RomM address and the token.

## argosy-sigil

[argosy-sigil](../android/app/src/main/assets/licenses/sigil-LICENSE.txt) identifies
game files and finds and copies emulator saves. SaveHalla ships version 2.0.0
unmodified, and `scripts/verify-sigil.sh` checks its SHA-256. Sigil reads Xbox saves
only from a drive image, so for hakuX, which keeps its drive as plain folders, SaveHalla
builds the same zip sigil would.
