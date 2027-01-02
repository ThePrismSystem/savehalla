# How SaveHalla works

SaveHalla is two programs: the app that you see, and a helper that runs as root. Other apps
cannot open the emulators' own folders, so the helper reads and writes the files in them. The
helper does this work only, and only for the app. The app does everything else. It also reads
and writes the saves in shared storage itself. Examples are the saves of Azahar and
WatermelonDS, and saves in a folder that you chose in an emulator.

## From a closed game to RomM

1. You close a game. The helper sees that the emulator closed: its last process stopped, or
   the emulator was in the background for 30 seconds. If it stops later, SaveHalla syncs again.
   Android can keep the process of a closed app in memory. Without a window, also in the list of
   recent apps, the emulator counts as closed.
2. The helper tells the app. If the app does not run, the helper starts it.
3. The app finds the emulator's save folder, and all folders to which the emulator's settings
   move saves. Then it reads the saves and save states through the helper. For memory card
   saves it uses [argosy-sigil](#argosy-sigil), which knows the layout of each emulator. When
   one card holds more than one game, sigil copies only the save of that game.
4. The app finds the game of each save, as [this section](#which-game-a-file-is) explains. It
   uploads the saves that changed after the last upload.
5. If the app cannot connect to RomM, the upload waits and SaveHalla tries again later. A
   check about every 6 hours finds saves that this process missed. Android can delay this check.
   SaveHalla also does this check when the helper starts again, and for an emulator when you turn
   it on. The check skips an emulator that is running, because the emulator can be writing a save.

Saves and save states also upload over mobile data. Only game uploads and automatic updates wait for
Wi-Fi or a different unmetered network.

SaveHalla also syncs on a network without internet, such as a home network, if RomM answers there. On such
a network, SaveHalla first checks that RomM itself answers. It sends your sign-in only after that, so the
sign-in page of a hotel does not get it.

If RomM does not answer, each try waits longer than the one before, to a maximum of 5 hours. SaveHalla
tries again immediately when you open the app. It also does this if the device connects to a different
network while the app runs, but at most one time in 15 minutes.

Android limits the background work of an app that you do not open for many days. A sync can then start
late, in rare cases a day. To prevent this, open the Android settings for SaveHalla, select the battery
settings, and select "Unrestricted". The names are different on some devices. SaveHalla does not change this
setting.

If SaveHalla can read only some of the saves of an emulator, it still uploads the saves that changed. In
two-way sync, the save states and the questions about different saves then wait until it can read all of them.
If two of your files are the same game in RomM and SaveHalla finds a save for only one, that save waits too.

If a restore stops before it is complete, SaveHalla puts back the save from before it. This does not need a
network or RomM, and it also occurs for an emulator that you turned off. Until the save is back, SaveHalla does
not sync that game. If another of your files is the same game in RomM, that file waits too. If another emulator
saves in the same file, that emulator also waits with the game. The Status screen then names the emulator of the
restore, and the cause if SaveHalla could not put the save back.

If you removed the emulator of the restore, SaveHalla can usually still put the save back. If it does not know where
the files were, it stops waiting and tells you to check the save in the game. The save from before the restore
stays in Older saves.

If the save was on an SD card that is not in, SaveHalla waits for the card. If you set the emulator to a different
folder, SaveHalla stops waiting and syncs the game there. The save from before the restore stays in Older saves.

A settings file can tell SaveHalla where the saves are. If SaveHalla cannot read that file, or
cannot open the folder that the file names, it stops the sync. The Status screen then shows the
problem. SaveHalla does not use the emulator's default folder in this case, because that folder
can hold older saves or no saves.

RetroArch is different. If it cannot open the folder in its settings, it saves in its default folder.
SaveHalla then uses that folder too, and the Status screen tells you.

If the setting that named the folder is gone, one sync also stops. The next sync uses the
default folder, because the emulator also uses it by then.

SaveHalla records the folder of each save. If an emulator uses a new folder, its saves there can be
older than the saves that you synced. In two-way sync, SaveHalla compares them with RomM and asks you
about each save that is different.

### The first sync

The first sync takes longer than the later ones, because SaveHalla does not know your games yet. It
does these steps:

1. It reads the settings of each emulator, for the folders of its saves and games.
2. It scans your game folders for files that can be games. All emulators use the same scan. If an
   emulator's settings name a folder that is not in the scan, SaveHalla then scans only that folder.
   The scan skips `downloaded_media` and `dev_flash` folders, because they contain artwork and firmware.
   It also skips files and folders whose name starts with a dot.
3. At the same time, it reads RomM's list of games. This can take some minutes if RomM has many games.
   All emulators use the same list.
4. For each emulator, it finds the game of each save. For this, it can be necessary to open many game
   files. SaveHalla remembers what it read, so a later sync does not open the same files again.
   Files without a readable ID are an exception. SaveHalla tries them again once a day.
5. It uploads the saves and save states.

The emulators do steps 4 and 5 at the same time. The setup screen shows the step of each emulator. You
can leave the screen, and the sync goes on.

## Two-way sync

You choose a mode during setup, and you can change it in Settings.

- Back up only is the default. It sends saves to RomM. It changes a save on the device only
  when you restore an older save, or [use a save in another emulator](#use-a-save-in-another-emulator).
  If you keep the saves of some emulators the same, SaveHalla changes them each time you play.
- Two-way sync also copies newer saves from RomM to the device.

In two-way sync, all devices upload a game's save to the same slot in RomM, `autosave`. In Back
up only, each emulator on each device uses its own slot. The slot has the name of the device and the
package name of the emulator. Thus an emulator does not replace the saves of another one.

In Back up only, each sync also compares the saves in RomM with the saves that the device sent. If
RomM lost a save, SaveHalla uploads it again.

Save states have no slots in RomM, and RomM keeps no older ones. In both modes, the newest upload of a state
replaces the state before it, from this device or from a different one.

Some emulators use the same names for save states, but cannot load each other's states. Examples are
NetherSX2 and ARMSX2, and two RetroArch cores for one game. Two-way sync copies a state only to the
emulator that made it, or to a version of it that can load the state. For example, PPSSPP and PPSSPP Gold
can load each other's states.

### After you close a game

SaveHalla looks in RomM for the saves and save states of that emulator's games. Then it does
these steps:

- It uploads the files that changed only on the device.
- It copies to the device the files that changed only in RomM.
- If a file changed in both places, this is a conflict. See [Conflicts](#conflicts).

Before each copy, SaveHalla makes sure that the emulator does not run. If you start the emulator
again, SaveHalla completes the copy that it started, and the other copies wait until the emulator
closes. The check every 6 hours does the same steps.

RomM's newest save can be older than the save that this device synced last. This occurs, for
example, after you restore RomM from a backup. SaveHalla handles it as a conflict and asks you. It does
the same for a save state.

After such a restore, RomM can also give a game the number that a different game had. If RomM no longer has
the save that this device synced last, SaveHalla first makes sure that the number is still that of the same
game. If it is not, SaveHalla reads RomM's list of games again before it copies a save.

SaveHalla does not sync the deletion of a save. If you delete a save on the device, SaveHalla
copies it from RomM again. If you delete a save in RomM, SaveHalla uploads it again.

SaveHalla looks at RomM again immediately before each upload. If a newer save or save state came there
after the sync started, SaveHalla does not replace it. It asks you.

An empty save file, or a new memory card that has no saves yet, counts as no save. A file that has
only the console's clock does not count as a save either. SaveHalla then copies the save from RomM
and does not ask you. If SaveHalla cannot read a save, it tells you. It does not replace that save
with RomM's unless you choose this. It never uploads an empty save state.

If you start a game while its save is missing, the game can make a new save. SaveHalla does not
upload this save over the one in RomM. It handles it as a conflict and asks you. SaveHalla also finds
missing saves while it cannot connect to RomM, and after you uninstall the emulator. If the save folder is on
an SD card that is out, its saves do not count as missing.

### When you start a game

1. The helper pauses the emulator when it starts, before it can load a save. Then the helper
   tells SaveHalla. If SaveHalla does not answer in 3 seconds, the emulator continues.
2. SaveHalla looks which saves are missing on the device. Then it asks RomM for newer saves of the
   emulator's games. It waits for a maximum of 2 seconds. If a sync of the same saves still runs,
   SaveHalla first waits some seconds for it. If RomM has no newer save, or does not answer in time,
   the emulator continues.
3. If RomM has a newer save, a popup on top of the emulator tells you. Press A for Use RomM's. The
   function of B depends on the save on the device:
   - If it did not change, B is Not now. The game starts with it, and nothing changes in RomM.
   - If it also changed, B is Keep this one. The next sync uploads it as the newest save. If no sync has
     found a save of the game on the device yet, that sync asks you again.

   You can also go to an answer with the D-pad. A then gives that answer.
4. The emulator continues after you answer, or after 45 seconds without an answer.

The popup ignores buttons for the first 0.7 seconds, because a press then can be for the emulator.

The popup can list more than one game. Your answer then applies to all of them, but Keep this one
applies only to the games whose save also changed on the device.

The helper can hold the emulator for one minute. The popup closes early if necessary, to keep 15
seconds of that time for the download.

Android 15 and later stop an app that does not start in 15 seconds. On these versions, the helper
holds the emulator for a maximum of 13 seconds, and the popup closes 5 seconds before that.

There is no popup if the emulator already runs in the background, or if another emulator that uses the
same save folder runs. Such a process can write the old save over the new one. A notification tells
you to close the game. SaveHalla copies the save when the emulator stops.

Some emulators, such as XenDroid and Asterwake, run the game in a process of its own. If such a game is
open, SaveHalla does not show the popup and does not write the emulator's saves. If the game is in the background,
SaveHalla can pause the emulator for a moment when you open it again. XenDroid can also start a game
directly from a frontend or a shortcut. SaveHalla does not do this check then, so start XenDroid itself first
if you played on another device.

If you do not answer, the emulator starts with the save on the device. Your choice waits on the
Status screen until the next sync. At that sync, SaveHalla does not ask about a save that changed
only in RomM, and copies it to the device. If SaveHalla cannot download a save, the choice also
waits and a notification tells you.

The popup needs permission to show on top of other apps. The helper gives this permission the
first time that it is necessary. If Android refuses, the choice waits on the Status screen. A
notification tells you that RomM has a newer save.

While this check runs, SaveHalla's own work on large game files for a different emulator or an
upload waits.

SaveHalla does the same check for emulators that name a save after the game's file, such as RetroArch
and WatermelonDS. It looks in the folder where each game saves.

At the start of a game, SaveHalla checks saves only. It copies newer save states after you close
the game.

### The same game in more than one emulator

Some emulators use the same save format. Examples are Azahar and 3comp, or Peanuts Native and Asterwake.
Thus, with two-way sync, they share one save in RomM for each game. If you play the game in one of them,
the others that can play it get that save. If their saves are different, SaveHalla asks which one to keep.
An emulator with a different save format has its own save in RomM, for example Eden.
If two such emulators have the same save, RomM keeps it one time. SaveHalla uploads the save of the second
emulator after you play the game in it.
[The emulators page](emulators.md) gives the save layout of each emulator. Emulators with the same layout
use the same format.

Peanuts Native, Eden, Citron Neo and Lemon do not play Switch 2 games, so SaveHalla ignores those games
for them.

SaveHalla copies a newer save from RomM without a question only if it was made from the save that you have here.
If it was not, or if this is not clear, SaveHalla asks you which one to keep. See
[How SaveHalla knows that a save is newer](#how-savehalla-knows-that-a-save-is-newer).

The Status screen has a row for each emulator that has a save of a game. If two emulators use the same
save file in the same folder, the game has one row with the names of both. If SaveHalla keeps the saves of
a game the same, the game also has one row.

In Peanuts Native, Asterwake, Banana Native and Alpine, you can choose a save folder for each game. Choose a
folder that holds only the saves of that game. If the folder also holds other saves or your game files,
SaveHalla cannot tell which files are the save. It then leaves the save of that game alone. The
Status screen tells you which folder to change.

### Use a save in another emulator

You can continue a game in another emulator with the save that you have. Select the game on the Status
screen and press R1, or tap "Use in another emulator". SaveHalla shows the emulators that can use the save
and are turned on. There are two ways:

- **Copy** puts the save in the emulators that you select, one time. SaveHalla selects the emulators without a
  save. Select an emulator that has its own save to replace that save.
- **Keep the saves the same** gives each new save of the game to the others after you close one of these
  emulators. "Same save in all emulators" on the Emulators screen does this for all games. You can still
  turn it off for one game.

SaveHalla copies the save on the device, in Back up only and in two-way sync. It makes a backup of each
save that it replaces, and you can restore it from Older saves. It does not write to an emulator that is
open. If you keep the saves the same, that emulator gets the save after you close it. If you selected
**Copy**, close the emulator and select **Copy** again. A game that you left with the Home button is still
open, so also remove it from the list of recent apps.

These emulators can use the saves of one another:

| System | Emulators |
|---|---|
| PlayStation | DuckStation, ARMSX1, Lemuroid, RetroArch (SwanStation, Beetle PSX, Beetle PSX HW, PCSX ReARMed) |
| PlayStation 2 | NetherSX2, ARMSX2, EmuCoreX |
| PSP | PPSSPP, RetroArch (PPSSPP) |
| Game Boy, Game Boy Color | PokeDaisy, Lemuroid, RetroArch (Gambatte, mGBA, SameBoy, VBA-M) |
| Game Boy Advance | PokeDaisy, Lemuroid, RetroArch (mGBA, gpSP, VBA Next, VBA-M) |
| Nintendo DS | WatermelonDS, melonDS, SeedlessDS, PokeDaisy, Lemuroid, RetroArch (melonDS, melonDS DS, DeSmuME) |
| Nintendo 64 | Gopher64, Joey64, Lemuroid, RetroArch (Mupen64Plus-Next) |
| 3DS | Azahar, 3comp, Pocket Native, ctrnative, PokeDaisy |
| GameCube | Dolphin, PokeDaisy |
| Wii | Dolphin, WiiDS |
| Wii U | Cemu, Fractal |
| PS3 | aPS3e, ARMSX3, RPCSX |
| Switch | Eden, Citron Neo, Lemon, Peanuts Native, Asterwake, Banana Native, Alpine |
| Switch 2 | Asterwake, Banana Native, Alpine |

The two Xbox emulators, hakuX and X1 BOX, do not share saves. Each one signs the saves of some games with its
own keys, so a game can say that a save from the other one is damaged.

The versions of one emulator can also use the saves of one another, for example Dolphin and DolphinCS, or
NetherSX2 and NetherSX2-Turnip. Most save states work only in the emulator that made them, so
SaveHalla does not copy them here. If you delete a save in one emulator, the others keep
theirs. If their saves are kept the same, SaveHalla then puts the save back in that emulator.

If the emulators have different saves when you turn this on, or if you played in two of them before
SaveHalla could copy, SaveHalla asks which save to continue with. It also asks if an emulator now uses
another profile or save folder. The save that changed last is selected. Until you answer, all saves
stay as they are. The save that you choose goes to RomM as the newest. If you choose "Keep them separate",
each emulator keeps its own save of that game.

If SaveHalla cannot copy a save, the Status screen shows "Copy failed" for the game. Select the game to see
the reason. SaveHalla tries again after you close one of the emulators, and at each periodic check.

If you start a new game in one of these emulators, for example after you install it again, its save is
the newest, and SaveHalla copies it to the others. To get the earlier save back, use Older saves.

RomM keeps one save for a game whose saves are the same. If you turn this off, each emulator goes back to
its own saves in RomM. SaveHalla uploads the save that an emulator has now, unless RomM has that save already.

Each device has its own setting for this. Use the same setting on all of your devices, and install 0.1.0-beta.3
or later on all of them. If not, SaveHalla can ask you again each time another device uploads a save.

### Backups on the device

Before SaveHalla writes a save from RomM, it makes a backup: it copies the device's files for that
save to its private folder. If the write fails, SaveHalla restores these files and removes the files
that the write added. If you start the emulator during a long write, SaveHalla does the same.

If the app stops before the write is complete, the next sync restores the files first. You can
play the game before that sync. Thus SaveHalla first makes a backup of the files as they are, and
tells you.

If SaveHalla cannot restore the files at that sync, it tells you why and tries again at each sync. Do not
play the game until the save is back. If you play it, SaveHalla keeps your files, and tells you if the
save can be a mix of two saves.

Older saves lists the backups of a game and can restore them. SaveHalla deletes them after 30 days,
unless you set "Keep backups" to Forever in Settings. The clock of the device does not change this,
because SaveHalla counts the time that the device is on. Each time that the device is off counts for
one day at most, so a backup can stay longer.

A backup goes back only to the folder that it came from. If the emulator now uses a different save folder,
SaveHalla cannot restore it.

### Your data folder

SaveHalla keeps its settings and backups in its private folder. Only SaveHalla and apps with
root can open that folder. If you uninstall SaveHalla, clear its data or reset the device, Android
deletes the folder.

You can choose a folder of your own, at the first start or later in Settings. SaveHalla then puts
these files there:

- A copy of its settings, your answers, the sync history, the list of your games, the list of RomM's
  games, and the list of uploaded games. SaveHalla updates this copy after each change.
- The backups. They move there one minute or more after the restore is complete.

If the folder is not empty, SaveHalla makes a `SaveHalla` folder in it. Your RomM sign-in, unfinished
work and temporary files stay in the private folder. Use a different folder for each device.

Other apps with access to your files can read and change your folder. Thus SaveHalla continues to
work from its private folder, and reads your folder only when you restore from it:

- To restore the settings after a reset, choose the same folder in the setup. SaveHalla shows the
  RomM server in these settings, so you can see that it is yours. Then sign in again. SaveHalla
  makes the list of games again.
- After such a restore, SaveHalla cannot know which save is newer. If a save on the device is
  different from the save in RomM, two-way sync asks you which one to keep.
- SaveHalla does not delete backups from before a reset. You can delete them from the folder.
- SaveHalla knows the backups that it made since the last reset. If a backup is older, or if another
  app changed it, SaveHalla restores only files that belong to that one game.

If SaveHalla cannot open the folder, for example because the SD card is out, the Status screen tells
you. Saves continue to sync, and new backups stay in the private folder until the folder is
back.

### Shared memory cards

Some emulators keep the saves of all games in one memory card file. When RomM has a newer save for
such a card, sigil writes only that game's save to the card on the device. The saves of the other
games do not change.

If the card changed on the device after the last sync, SaveHalla reads the save of the game on it. If that
save did not change, because you played a different game, SaveHalla downloads the newer save from RomM. If it
changed, this is a conflict, the same as for other saves. If a write fails, SaveHalla restores the full card.

### Conflicts

There is a conflict when a save changed on the device and also in RomM after the last sync.
SaveHalla does not choose a save for you. The Status screen shows "Two different saves" for the
game, and a notification tells you.

The question shows a date for each save:

- For the device's save, the date is when you last played, and the question names the emulator.
- If the device's save is on a memory card with saves of more than one game, the question shows no date
  for it. The date of the card can come from a different game.
- If a different emulator on this device made RomM's save, the date is also when you last played.
- Each save that SaveHalla uploads has a label in RomM with the time that you last played and the
  emulator, for example "Played 2026-12-31 17:05 UTC in Azahar". For a save from a different device, the
  question shows that time, the emulator and the device.
- A save has no such label if it came from an older version of SaveHalla, from a different app, or from a
  memory card with saves of more than one game. Its date is then when RomM received it. The save can be older than that date.

You then have three choices:

- Press A to keep RomM's save. SaveHalla makes a backup of the device's save.
- Press B to keep the device's save. RomM's save stays in RomM as an older save, up to the number
  that you set.
- Press X to decide later.

You can also go to an answer with the D-pad. A then gives that answer, and the button list shows it.

Your answer is only for the save that it was about. If that save is gone before the next sync, the answer does
not count for a new save. If SaveHalla cannot read the save that you keep, the answer counts only until the
game changes its files. Then SaveHalla asks you again.

RomM keeps no older save states. If you keep the device's state, it replaces RomM's
state permanently.

There is also a conflict when RomM refuses an upload because a different device saved to the slot
first. If this emulator cannot use that save, there is no conflict, and SaveHalla uploads yours.

Your answer applies only to those two saves. If one of them changes before you answer, the question
changes to the new saves. If one changes before the next sync, SaveHalla can ask again.

### How SaveHalla knows that a save is newer

In two-way sync, each save that SaveHalla uploads gets a second label in RomM, for example "Made from save 123".
The number is RomM's ID for the save that you played from. If you kept the device's save in a conflict, it is the
ID of the save that the question showed. The first save of a game does not have this label.

Another device follows these labels from the newest save back to the save that it has. If it finds its save, it
copies the newest one. If the line goes past its save, you get a question. Do not remove these labels in RomM.

Saves from SaveHalla 0.1.0-beta.2 and earlier versions do not have the label, and RomM deletes old saves. If the
labels do not reach back far enough, SaveHalla copies the newest save only if all later saves came from emulators
with the same save layout. If not, it asks you. It also asks you if RomM no longer has the save that the device
synced last, and the line starts with a save that has no label. This can occur after you delete saves in RomM, or
if you did not use the device for a long time.

While one of your devices has SaveHalla 0.1.0-beta.2 or an earlier version, you can get questions that are not
necessary. Update all of your devices.

An older save can become the newest one in RomM again. SaveHalla 0.1.0-beta.2 and earlier versions could
cause this. SaveHalla asks you before it copies such a save to the device.

### Two files of one game

RomM keeps one series of saves for each game. Two files on the device can match the same RomM
game, for example a game and a hack of it. SaveHalla then syncs only the best match. It uses this
order:

1. Your own answer
2. The hash of the file
3. The game ID
4. The name

If two files match equally well and both have saves, SaveHalla syncs neither of them until you
choose one on the Status screen.

The discs of one game can be separate files, such as `Game (Disc 1).chd` and `Game (Disc 2).chd`.
SaveHalla syncs them as one game. If each disc has its own save file, SaveHalla syncs the newest
file. This occurs, for example, in RetroArch without a playlist.

Two games in RomM can have the same game ID and use the same save file on the device. An example is a GameCube
game on two discs, if RomM has each disc as a separate game. SaveHalla uploads each new save for both games. If RomM
has a different save for each game, SaveHalla downloads the newest one. If the other save is an older save of the
same game, SaveHalla replaces it in RomM. If SaveHalla cannot tell that, it asks you. If the save on the device comes
from the older of the two saves, SaveHalla also asks before it uploads your progress. Until you answer, it uploads
that save for neither game.

## The Status screen

The Status screen lists every game that has a save, in groups by console. The consoles are in order of
their company, and then of their year. They are closed at first, unless there is only one console, you
search, or you show only the games that are not backed up.

- "Find a game" searches the names of the games.
- Recent shows the last 20 games that synced. Needs an answer shows the questions. Not backed up shows
  the games whose saves stay on the device.
- The two marks at the end of a row are this device and RomM. A filled mark has the latest save.
- If SaveHalla cannot back up a game, its row is grey and gives a short reason. The details give the
  full reason and tell you what to do.
- "Only in RomM" means that RomM has a save of the game, but this device has none. In two-way sync,
  SaveHalla copies it here if the emulator can read it. In Back up only, open Older saves and choose
  Restore to get it.
- If a save waits to sync, the details give the reason.
- "Emulator is off" means that you turned off the emulator while its save and the save in RomM were
  different. To choose which one to keep, turn on the emulator.
- If a game in RomM has a save on this device, but SaveHalla cannot find the game file, a line above
  the games tells you. If you still have the file, add its folder in Settings. If the save went to RomM
  before you deleted the file, there is no such line.
- A line above the games also tells you if your sign-in to RomM has ended or ends in less than 7 days, if
  SaveHalla cannot copy its data to your folder, or if it could not read the games in RomM for more than a day.

The sentence at the top is about the saves that SaveHalla knows. For an emulator that plays systems
that SaveHalla cannot back up, such as RetroArch, the Emulators screen names some of these systems.
It also names the saves whose game SaveHalla does not know. If you still have such a game, add its
folder in Settings, then play the game once.

Select a game to see the times of its latest save and its latest save state, on this device and in
RomM. The Details button also shows:

- how SaveHalla found the game in RomM
- where the save, the save states and the game file are
- the version of the emulator, or its core
- the last sync

With a gamepad, the menu button opens the details, and R1 opens "Use in another emulator". X goes to the
next question, if there is one.

## Older saves

RomM keeps the earlier saves of a game. "Older saves to keep" sets the maximum number, and the default
is 10. The limit applies to each slot, so in Back up only each emulator on each device has its own
limit. With No limit, RomM uses its own limit. That is 50 saves for each slot, unless the RomM administrator changed
it.

To see the older saves of a game, select the game on the Status screen and press A, or tap "Older
saves". The list shows the newest save first, with the time and the device of each one.
It contains the saves of both sync modes: those in the slots of this device, and those in the slot
`autosave` of two-way sync. If two emulators have a save of the game, the list shows the saves of the
emulator in the row that you opened. If you keep their saves the same, it shows the saves of both.

Restore copies a save to the device. Close the emulator first. SaveHalla then does these steps:

1. It makes a backup of the current save, as in two-way sync.
2. It writes the older save to the device.
3. It uploads that save, which becomes the newest save in RomM. In two-way sync, your other
   devices also get it.

SaveHalla writes the save to the folder where the emulator reads it. For a RetroArch game, that is the
save folder of its core. For a WatermelonDS game, it is the folder of the game, or the folder that you
chose in WatermelonDS.

Below RomM's saves, SaveHalla lists the backups of that game on this device. Restore works the same
way for them. If games share a memory card, a backup of the card also restores the saves of the other
games on it.

## The helper

The helper is a Java process with the name `savehalla-helper`. It runs as root from SaveHalla's
own APK, with `app_process`. It listens on an abstract local socket that has the name of the app's
package.

- The helper accepts a connection only from a process with SaveHalla's user ID. It reads this ID
  from the socket's peer credentials. It refuses all other apps.
- The app connects only to a helper that runs as root and has the same version as the app. After
  an update, the app stops the old helper and starts a new one. When you uninstall SaveHalla, the
  helper stops in less than one minute. It also stops if you install SaveHalla again in that time.
  Before it stops, it removes its line in the firmware's boot script and the start file, if they are
  there. If the helper does not run when you uninstall SaveHalla, they stay. The line then does nothing,
  because the APK that it names is gone. You can delete `Download/SaveHalla`.
- The helper can list folders, read file details, and read files and small text files. It can
  report when emulators start and close, and which folders an emulator has permission for. It can
  stop itself.
- For two-way sync and restores, the helper can also write and delete files. It can pause an
  emulator that starts and let it continue. It can let SaveHalla show the popup on top of other
  apps.
- Before SaveHalla writes a save, the helper ends the process that Android kept of a closed emulator.
  If that process started the game again, the game would continue with its old save. The helper uses
  Android's own command for this, which does not stop an app that you use.
- With the Run script as Root starter, the helper adds or removes its own line in the firmware's
  boot script.
- The helper writes the new data to a temporary file in the same folder. When that file is
  complete, it replaces the old file. If the write stops early, the old file does not change, and
  the helper deletes the temporary file when SaveHalla disconnects.
- The drive image of X1 BOX is an exception. It has the saves of all games and a size of about 8 GB, so the
  helper writes only the changed parts, in the file itself. If the write stops early, SaveHalla puts the
  saves of that game back from its backup.
- The new file gets the owner of the file that it replaces, or the owner of its folder. The files
  of an Xbox save also get the times that they had at the backup.
- The helper reads and writes only in the folders of one emulator package. These are its private
  folder and its `Android/data` folder on each storage volume. The app names the package when it
  connects, and it makes a new connection for each emulator that it syncs. The helper refuses a
  connection that names more than one package.
- Only the main user of the device is supported. SaveHalla does not sync an emulator in a work profile, for
  a second user, or in a clone of an app.
- The helper resolves symlinks and `..` before it checks a path. It refuses a path that goes out of
  the emulator's folders.
- The emulator owns those folders and can replace a folder with a symlink after the check. Thus
  the helper opens each folder in the path without links. It makes a new file itself, and sets the
  owner through the open file. It also refuses a symlink in the place of the emulator's own folder,
  unless it goes to the folder of the same emulator on another storage volume.
- To see emulators start and close, the helper reads the system event log (`logcat -b events`). It
  also checks `/proc` every 2 seconds, and before SaveHalla writes a save. A process counts as an
  emulator only if it has the user ID of the emulator's package, for the main user of the device.
- Before the helper pauses an emulator, it notes this in `/dev`, where only root can write. If
  something ends the helper then, the next helper lets that emulator continue. It does not touch a game
  that another tool paused.

### How the helper starts

SaveHalla starts the helper with one of these methods, which depends on the device:

- su, through [libsu](https://github.com/topjohnwu/libsu), for Magisk, KernelSU and APatch. Your
  root manager asks you to allow SaveHalla. Magisk 31.1 and newer do not ask: open Magisk, go to
  Superuser and turn on SaveHalla. KernelSU and APatch do not ask, and they hide su from SaveHalla
  until you allow it: open the app of your root manager, allow SaveHalla, then go back to SaveHalla.
  Android hides the private folders of other apps from each app, so SaveHalla asks su for a shell
  that can see them. If the folders are still hidden, the helper does not start, and SaveHalla tells
  you.
- The Thor's root service. The AYN Thor's firmware supplies it to run commands as root.
- The firmware's Run script as Root menu, on devices that have one.

For the menu, SaveHalla writes `Download/SaveHalla/start-savehalla.sh`. This file has one line, which
starts the helper the same way as the other methods. You choose the file in the menu. SaveHalla
makes a new file only when you press the button to start the helper. It deletes the file when the
helper runs, or after 5 minutes. If the helper stops at another time, a notification asks you to open
SaveHalla and start it. SaveHalla uses this method if you chose it in the setup, or if the
device has no other method. If root does not start the helper, the Status screen and Settings show the
reason and a Run script as Root button. If the helper then starts from the file, SaveHalla
continues to use this method.

> [!WARNING]
> First press the button to start the helper in SaveHalla. Then choose the file immediately. The menu
> runs the file as root, and an app with access to `Download` can change the file before you choose
> it. Do not choose a file that was there before.

If Start at boot is on, SaveHalla starts the helper again after each restart of the device. If the
helper stops, the Status screen tells you and shows a button to start it. The notification also
tells you. Tap it to open SaveHalla. If a start fails, the notification, the Status screen and
Settings show the reason. If you must do something first, such as allow root, SaveHalla does not
keep asking your root manager. SaveHalla removes a notification when its problem is solved.

If Start at boot is off, SaveHalla does not see that you close a game until the helper starts. The
check every 6 hours also starts the helper, if it can do this without you.

The Run script as Root menu cannot start a script at boot. AYN's firmware runs
`/data/boot_start.sh` as root at boot, so the helper uses that file:

- When you turn on Start at boot, the helper adds its start line to the file.
- When you turn off Start at boot, the helper removes the line. If the helper does not run at that
  time, the line stays until the helper starts again.
- SaveHalla changes the file only if root or Android itself owns it.
- The line names SaveHalla's installed APK file. Android deletes that file when you update or
  uninstall the app, so the line cannot run other code as root.
- After an update, open SaveHalla, press Start root helper and choose the file in the menu one time.
  The helper then changes the line to name the new APK.
- If the device does not have the file, a notification after a restart tells you how to start the
  helper from the menu. Open SaveHalla first, and press Start root helper.

## Which game a file is

SaveHalla starts from the saves. One time each day, it lists the files in the game folders and reads
RomM's list of games. The game folders are those that you added, and those in the settings of the
emulators that you turned on. If a game with saves is not in RomM's list, SaveHalla reads the list
again at the next sync, if the list is more than 15 minutes old. To do both immediately, use "Look for
new games" in the settings.

SaveHalla does not open most of the files. When it syncs an emulator, it opens the files that it needs
to find the game of each save on the device and in RomM:

- Some emulators give a save the name of the game's file, such as RetroArch and WatermelonDS. This name
  identifies the game.
- Other emulators give a save the ID of the game, or keep it on a memory card. SaveHalla reads the
  IDs of that system's games until it finds a game for each save. This is a small read for each
  game. SaveHalla keeps the IDs that it read.
- If a RomM save matches none of those games, SaveHalla looks for the file by title, size, ID and
  hash, in that order.

If a save has the ID of a RomM game, but SaveHalla cannot find the file of that game, the Emulators
screen gives the name of the game. An update or DLC file of a Switch or PS3 game is not a game of its own.
SaveHalla finds this out from the file, and shows only the base game. If SaveHalla does not
find a file of the base game, it uses the update or DLC file for the save.

SaveHalla cannot always find a game that you renamed if its only save is in RomM. This occurs when
the file has no ID and its size is different from RomM's. After the game has a save on the device,
SaveHalla finds it.

SaveHalla reads the games in an emulator's own folder through the helper during the sync of that
emulator.

SaveHalla matches a file to a RomM game in this order:

1. By your answer: the answer that you gave before to "Which game is this?".
2. By file: the file has the same hash as a file in RomM, for a game on the same system. SaveHalla
   calculates the hash of a file larger than 256 MB only in one case. The game ID did not give a
   match, and RomM has a file whose size agrees. For systems whose games all have an ID (Switch, 3DS,
   Wii U, PS3 and PS Vita), SaveHalla tries the ID and the name before the hash. It then calculates the
   hash only in two cases: RomM has a file of the same size without a known ID, or more than one RomM
   game has the ID and one of them has a file of the same size. Different games can
   have the same playlist or disc sheet (`.m3u`, `.cue` or `.gdi`). If only the hash of such a file agrees,
   SaveHalla asks you "Which game is this?", unless the game IDs differ.
3. By game ID: the ID in the game's header is the ID of a RomM game for that system. An example is
   `GSHE01` for a GameCube disc. If the header does not give the ID, SaveHalla can use the ID in the
   name of the file, on the device and in RomM. This applies to the systems whose games all have an ID.
   If SaveHalla does not know the hash of a file yet, it first looks for a RomM game with the same file
   name and size on that system. If there is only one, and its ID is not different, it is the game.
4. By name: the name of the file agrees with the name of a RomM game for that system. SaveHalla
   ignores tags in brackets, punctuation, accents and "The". If both names give a region, the
   regions must agree. SaveHalla also reads short regions such as `(U)`, `(E)` and `(J)`. If SaveHalla
   knows both game IDs, the IDs must also agree. An exception is a later disc of a set, as RomM keeps
   only one ID for the set.

The Details button of a game on the Status screen tells you how SaveHalla found it in RomM.

If more than one RomM game agrees, SaveHalla asks "Which game is this?" and keeps your answer. It also asks
if the game ID or the name agrees, but only one of the two files is a hack, a beta, a demo or a prototype by
the tags in its name. You can also answer that the game is not in RomM. Its saves then stay on the device.

SaveHalla matches a save to a game by the ID in the save's file name or header. It matches a save
state by the name that the emulator gives it. If SaveHalla cannot read the ID of a game from its
file or from another place, the game can still match a RomM game by file or by name. But SaveHalla
cannot back up its saves, and the Status screen tells you.

Some games do not need an ID in their file, because the emulator gives the save the name of that file.
RetroArch and WatermelonDS do this. For a Switch or Wii U game, SaveHalla can also get the ID from one of these places:

- The name of the file, for example `Game [0100152000022000].xci`
- A RomM game with the same title and region
- An update or DLC with the same title and region, on the device or in RomM

Only one file on the device can have that title.

A Switch file (NSP or XCI) is a list of smaller files. SaveHalla reads only the names and the headers
of these. In many NSP files, the name of the ticket contains the ID. If not, the headers contain it,
and they are encrypted. If you gave Eden, Citron Neo, Lemon or Peanuts Native a `prod.keys` file, SaveHalla reads the key
for game headers (`header_key`) from it. It uses no other key. The key stays in memory: SaveHalla does not write it to a file or a log, and does not send it.

## Games that RomM does not have

If "Upload games RomM doesn't have" is on, SaveHalla uploads the games with saves that RomM does not
have. Their saves can then sync. When you turn it on, you must sign in again, because the upload
needs RomM's permission to add games. The upload runs when you turn it on and two times each day. It
uses only Wi-Fi or a different unmetered network. Before it sends a game, SaveHalla compares the hash
of the file with RomM's files, so that RomM does not get a game two times. If only the hash of a disc
sheet agrees, SaveHalla asks you "Which game is this?" and does not send the game. If RomM has a different
file with the same name, SaveHalla does not send the game, and the details of the game show a note.

- SaveHalla uploads only games on the systems of the emulators that you turned on. RomM must already
  have the system. If RomM does not have it, the details of the game show a note. SaveHalla tries again
  after you add the system.
- SaveHalla does not upload these games:
  - games for which you answered "Which game is this?"
  - games that are folders
  - games that you installed in an emulator
  - playlists (`.m3u`) and the discs in them, also if the playlist has one disc. The details of such a game
    tell you this.
- SaveHalla uploads a cue or gdi sheet first. It uploads the track files after RomM lists the game.
- After the upload, SaveHalla asks RomM to scan that system, so that RomM shows the game. It looks
  again after 15 minutes. If RomM does not allow the scan, the details of the game show that the upload
  is complete and that the game waits for RomM's next scan.
- If SaveHalla cannot upload a game, its details show the cause. SaveHalla tries again on the
  next run. If RomM refused the file, SaveHalla tries again only after the file changes.
- A notification shows during the upload of a game, so that Android lets a large upload complete. If
  an upload stops, it starts again from the beginning, after the other games.

## RetroArch

RetroArch can sync saves with RomM itself, through RomM's WebDAV address for RetroArch. SaveHalla
reads `retroarch.cfg` to find the address of RetroArch's cloud sync. If it is the same RomM server,
SaveHalla does not sync RetroArch, and the Emulators screen tells you. If not, SaveHalla syncs
RetroArch's saves and states for the systems that sigil can sync. The
[emulators page](emulators.md#retroarch) gives the details.

SaveHalla must know which core plays a game, because each core has its own save files. It gets the core
from RetroArch's history and playlists. If they do not contain the game, SaveHalla uses the core whose
folder has a save with the name of the game. If RetroArch does not sort saves by core, or the save is only
in RomM, SaveHalla uses RetroArch's play time logs, or the only installed core for the system. If these do
not give the core, SaveHalla asks "Which core do you use for this game?" and shows the cores that you have
for the system. Your answer can count for all games of the system. To change it, select "Change core" on
the game. SaveHalla does not guess, because a wrong core could
mix up saves.

## Two screens

Some devices, such as the AYN Thor, have a second screen on which apps can draw. On these devices,
the second screen shows the selected game while the Status screen is open. Details, Older saves, "Use in
another emulator" and the question before a restore open there too. The gamepad controls the two screens. On a device with
one screen, all of this is beside the list, or below it if the screen is narrow.

## What SaveHalla sends to RomM

- When you sign in, SaveHalla first looks for RomM at the address that you typed. If that address leads to
  `https://` on the same host, SaveHalla uses `https://` from then on. It never sends your sign-in or your saves
  to a different host because of a redirect. Then SaveHalla sends:
  - a hash of Android's ID for SaveHalla on this device, so that RomM sees the same device after
    you install SaveHalla again
  - the name of the device
  - the name and version of the app
  - the permissions that it asks for: `me.read`, `roms.read`, `platforms.read`, `assets.read`,
    `assets.write`, `devices.read` and `devices.write`. With game uploads on, it also asks for
    `roms.write` and `tasks.run`. If you approve the sign-in without one of the first seven, SaveHalla
    does not sign in, and tells you which one is missing.
- To match games, it asks for the list of systems, the games with their files, and the saves and save
  states in RomM. These show which games have saves.
- For each upload, it sends the save or save state file, its RomM game, the emulator and its version,
  and the ID of this device. For a save state, RomM also gets the name of the emulator that made it, in the
  field for the core. For a save, it also sends the slot and the hash of
  the file, and the labels that [Conflicts](#conflicts) describes. The slot has the name of the device and the
  package name of the emulator, or is `autosave` in two-way sync. If "Older saves to keep" is a number, RomM
  deletes the saves above that number.
- In two-way sync and for restores, it asks for a game's saves and save states and their files. It also
  asks which devices sent or downloaded a save, and for their names. RomM notes which saves this device
  downloaded.
- With game uploads on, it sends each game file that RomM does not have, in parts of 8 MiB, and the
  system of the game. Then it asks RomM to scan that system.

SaveHalla uploads game files only if "Upload games RomM doesn't have" is on.

## Updates

SaveHalla looks for a new version on GitHub once a day, and when you select "Check now" in Settings.
It asks GitHub for the list of releases, and does not send data about you or your device. As with each
website, GitHub sees the address of your network.

If you have an alpha, beta or release candidate, SaveHalla shows you all newer versions. If you have a
stable version, it shows you stable versions only.

To update, select "See what's new" in Settings or "Update ready" on the Status screen. SaveHalla shows
what changed in each version that you missed. Then select "Update". The first time, you must permit
SaveHalla to install apps. Android 11 also asks you to install each update.

"Automatic updates" in Settings is off at first. If it is on, SaveHalla installs new versions without a
question, and shows you what changed when you open it again. It does this only if:

- The network is unmetered, such as Wi-Fi.
- No emulator that you turned on runs.
- SaveHalla does not sync, restore or upload at that time.
- SaveHalla is not open on the screen.

If Android does not let SaveHalla install apps, SaveHalla does not update itself. To open the Android
setting, turn automatic updates off and on again.

Automatic updates are not available in three cases:

- You start the helper with Run script as Root. An update stops the helper, and SaveHalla does not
  back up your saves until you start it again.
- Obtainium or a store installed SaveHalla. Then only that app updates it automatically.
- The device has Android 11, which asks you before each update.

Before each install, SaveHalla makes these checks. If one fails, it deletes the download and keeps your
version:

1. The SHA-256 of the file is the one in the release.
2. The app is SaveHalla, and its signing certificate is the certificate of the version that you have.
3. The version is newer than yours, and is the version that the release names.

SaveHalla downloads updates with HTTPS only. It does not install older versions.

## What stays on the device

- The RomM token, which SaveHalla encrypts with a key in the Android Keystore.
- The settings and the list of games, matches and uploads, in the app's private folder and in your
  data folder, if you chose one.
- Copies of the saves that two-way sync and restores replaced.

The logs do not contain the RomM address or the token.

## argosy-sigil

[argosy-sigil](https://github.com/rommapp/argosy-sigil) identifies game files, and finds and copies
emulator saves. Its licence is [MPL-2.0](../android/app/src/main/assets/licenses/sigil-LICENSE.txt), and
"Licences" in Settings shows the licence of each library in SaveHalla. SaveHalla contains version 2.3.0
without changes, and `scripts/verify-sigil.sh` checks its SHA-256.

Sigil reads Xbox saves only from a drive image. The emulator hakuX keeps its drive as plain
folders, so SaveHalla makes the same zip for it that sigil makes from an image. X1 BOX has a drive
image. Sigil has no list of the games in an image, so SaveHalla reads the names of their folders itself.

On a PlayStation, PlayStation 2 or GameCube memory card, each save has the ID of its game. SaveHalla does
not restore a backup that has no save with an ID of the game. Nothing on the device changes then, and the message
tells you what you can do.

Sigil does not know the saves of Play!, PICO-8, ScummVM, Vita Native and some games of WiiDS. SaveHalla
packs the files of these saves itself, without a change to them.
