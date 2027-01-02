# Changelog

All notable changes to SaveHalla are documented in this file. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and SaveHalla uses
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.1.0-beta.3] - 2027-01-02

### Fixed

- If you have a game in two emulators that can use the same saves, an old save in one of them no longer replaces
  newer progress in the other one. If this occurred before the update, SaveHalla asks you which save to keep.
- SaveHalla no longer replaces a save with one from another device that was not made from it. It asks you which one
  to keep. For this, each save now has a label in RomM that tells which save it was made from. Update all of your
  devices to 0.1.0-beta.3, and use the same setting for "Same save in all emulators" on all of them.
- After you restore RomM from a backup or delete a game's saves in RomM, SaveHalla no longer replaces a save that
  RomM lost with an older one from another device. It asks you.
- If you put an older save back, it now becomes the newest save in RomM, also when RomM has it already.
- If two emulators sync different saves of one game at the same time, SaveHalla now asks you which save to keep.
  Before, the save that arrived first in RomM was replaced on the device without a question.
- SaveHalla no longer replaces a save state in RomM that came from another device while a sync was in progress. It asks
  you which one to keep.
- If you install an emulator again or clear its data, and a game then makes a new save, SaveHalla now asks you
  before this save replaces the one in RomM. Before, it asked only if a sync with RomM had seen that the save was
  missing.
- If a save file is empty, for example because the battery ran out as the game saved, SaveHalla now copies the
  save from RomM again. Before, it did nothing, and the next new save went to RomM without a question.
- A blank memory card no longer causes the question about two different saves. SaveHalla now copies the save from
  RomM. This occurred most in Flycast, which makes a blank second card for all games.
- A Game Boy game with a clock that you opened in RetroArch but did not save no longer causes that question. The
  file with the clock does not count as a save.
- If you keep the save on the device and that save is gone before the next sync, your answer no longer applies to
  the next save that the game makes. The same applies if SaveHalla cannot read the save that you keep.
- SaveHalla no longer sends empty save states to RomM, where they replaced the good ones.
- If RomM's save state is older than the one that the device synced last, for example after you restore RomM from a
  backup, SaveHalla now asks you. Before, the older state replaced the one on the device.
- If RomM gives your games new numbers after you restore it from a backup, SaveHalla no longer copies the save of a
  different game to the device.
- If two games in RomM use the same save file on the device, such as the two discs of a GameCube game, SaveHalla now
  uploads each new save for both. Before, the save of the second game stayed old in RomM, and a new device could get
  that old save in place of the newest one. If an earlier version left such a save, two-way sync
  corrects it, or asks you if it cannot tell which save is newer.
- SaveHalla no longer asks about two different saves when you played a different game with the same game ID, such as
  a hack of a Nintendo 64 game.
- SaveHalla no longer asks about two different saves of a game when only a different game on the same memory card
  changed. If it does ask about a save on such a card, it no longer shows the date of the card as the date of the save.
- Newer saves from RomM for Dreamcast, Saturn and Sega CD games now download again after you save a different game on
  the same memory card. Before, the download could fail at each sync.
- If a PlayStation 2 save on a folder memory card had more folders than the newer save in RomM, SaveHalla could not
  copy the newer save to the device. Now it can.
- SaveHalla no longer shows the popup for a newer save, or writes that save, while a game of the same emulator is
  open. This could occur in emulators that run the game apart from their own screens, such as XenDroid and Asterwake.
- If a sync or a restore stopped before it wrote a save, SaveHalla could later put the earlier save over your new
  progress. Now it leaves that save alone.
- If two emulators save in the same folder and a restore in one of them stopped, SaveHalla could send the incomplete
  save from the other one to RomM. Now the other emulator waits until SaveHalla has put the save back, and the
  Status screen tells you which restore it waits for.
- In rare cases, a sync of one emulator could move the backup that a restore in another emulator had just made. If that
  restore then stopped, SaveHalla could not put the save back. Now new backups stay where they are.
- With "Auto Load State" on, RetroArch could load its automatic state from before over a newer save from RomM, so you
  lost progress. SaveHalla now moves that state to the backup of the earlier save and tells you. You can get it back
  from Older saves.
- If Android stops a sync, SaveHalla now immediately puts back a save that waits for it. Before, this could wait
  until the next check.

## [0.1.0-beta.2] - 2027-01-02

### Added

- SaveHalla now supports Iron Lemon, aPS3e Premium, Eden Optimized Nightly and Eden Legacy Nightly. It also finds
  the new version of Banana Native, which has a different package name.
- SaveHalla now accepts the certificate of your own authority for RomM, if you installed that authority on the
  device. If Android does not trust a certificate, SaveHalla tells you, and it does not offer `http://`.
- SaveHalla now syncs Azahar and PokeDaisy games in `.bcci` and `.bcxi` files, and Asterwake games in `.xci`,
  `.nsz` and `.xcz` files. It also finds PlayStation games in `.bin` files without a `.cue` file for DuckStation.
- SaveHalla now finds games on RomM's systems New Nintendo 3DS, Nintendo DSi and PSP Minis.
- SaveHalla now looks for games in the game folders that you chose in hakuX, XenDroid and XenDroid+.
- The Emulators screen now names the saves that SaveHalla does not back up because it does not know their games or
  does not support their systems. It also names RetroArch systems that SaveHalla cannot back up yet, such as SNES
  and NES.
- If SaveHalla cannot find the game file of a save, the Status screen now tells you, and tells you what to do.
- The Status screen now tells you if your sign-in to RomM has ended or ends in less than 7 days, if SaveHalla
  cannot copy its data to your folder, or if it could not read the games in RomM for more than a day. Settings
  shows when the sign-in ends.
- If SaveHalla could not read some of the data that you restored, Settings now names the files.
- If you let SaveHalla upload games, the details of a playlist (`.m3u`) now tell you that SaveHalla cannot send it.
- Settings now has a Licences page. It names the libraries in SaveHalla, with their licences.

### Changed

- hakuX and X1 BOX no longer share saves. Each app signs the saves of some games with its own keys, so the game
  can say that a save from the other app is damaged. If you kept these saves the same, SaveHalla now leaves each
  save in its own app, and the Status screen tells you so for two weeks.
- SaveHalla now syncs on a network without internet if RomM answers there, such as a home network whose internet
  connection is down.
- If a sync waits to try again, SaveHalla now tries immediately when you open the app or when the device connects
  to a different network. Before, it could wait for 5 hours.
- If only one of two files with the same game ID or name is a hack, a beta, a demo or a prototype, SaveHalla now
  asks "Which game is this?" before it syncs the save.
- If two games in RetroArch have files with the same name, RetroArch can keep one save file for both. SaveHalla now
  leaves both games alone and asks you to give one of the files another name. Before, it sent the save to both
  games in RomM. Save states that two games share also stay on the device, and SaveHalla tells you.
- SaveHalla now counts the 30 days of a backup by how long your device is on. Each time that the device is off
  counts for one day at most. The backups that you have now start at day 0.
- On the questions about two different saves, A now gives the answer that you select with the D-pad. Before, A
  always used the save in RomM. If you select nothing, it still does.
- The Status screen and the notification no longer say that every save on the device is in RomM. They now say this
  only of the saves that SaveHalla found a game for.
- With Run script as Root, SaveHalla now makes the start file only when you press "Start root helper". It deletes
  the file after 5 minutes if you do not use it, so other apps have less time to change it. If the helper stops,
  open SaveHalla and press the button first.
- If root does not start the root helper, the Status screen and Settings now have a "Run script as Root" button
  below the reason.
- If you refused root, SaveHalla no longer asks for it again every few minutes. Press "Start root helper" to try
  again.
- If you replaced the `Android/data` folder of an emulator with a link, SaveHalla now follows the link only to the
  folder of the same emulator on another storage volume. For other links, it shows an error that says what to do.
- "Start at boot" in Settings now says what happens if you turn it off.
- On a narrow screen, choices that do not fit beside each other are now below each other.
- The notification icon is now larger.

### Fixed

Wrong or lost saves:

- In beta.1, the save of a Dreamcast game may have gone to a different Dreamcast game in RomM, because their `.gdi`
  files are the same. SaveHalla no longer takes one for the other. It cannot move such a save back. If a save is
  missing or wrong, look at the older saves of your other Dreamcast games in RomM.
- If only a `.gdi`, `.cue` or `.m3u` file agrees with RomM, SaveHalla now asks "Which game is this?". The game does
  not sync until you answer.
- On a new device, the saves of more than one game can go on the same new memory card. SaveHalla now keeps all of
  them on it. Before, each new save could replace the card and remove the saves of the other games.
- A mod of a GameCube game can have the same ID as the game. SaveHalla no longer mixes the saves, save states and
  Dolphin settings of the two, and a restore of one no longer changes the save of the other. Update SaveHalla on
  all of your devices, because an older version can still mix them.
- SaveHalla no longer puts the large game data of Monster Hunter Freedom Unite (Europe) and Metal Gear Solid:
  Peace Walker (USA) in the PSP save. The next time that you save in one of these games, SaveHalla uploads the save
  without this data. Update SaveHalla on all your devices before you sync these games again.
- If EmuCoreX has no memory card in use, SaveHalla no longer downloads a save to a card that EmuCoreX ignores. It
  tells you to start a game in EmuCoreX once, or to pick a memory card. If you have the card
  `no card in use.ps2` from version 0.1.0-beta.1, select it in EmuCoreX. Your downloaded saves are on it.
- SaveHalla now finds a PlayStation or PlayStation 2 memory card if its name has other uppercase and lowercase
  letters than the emulator expects. Before, it could put a new, empty card in its place.
- SaveHalla no longer writes over a save file whose name differs only in uppercase and lowercase letters. It tells
  you which file to rename.
- If SaveHalla cannot read a memory card or some of the files of an emulator, two-way sync no longer uploads save
  states over newer ones in RomM. The questions about different saves and your answers also stay.
- If a file of a save disappears during a sync, SaveHalla no longer uploads the save without that file.
- If you start an emulator while SaveHalla prepares to write a save state, it no longer replaces the state.
- If you set the clock of your device ahead, SaveHalla no longer deletes the backups of your saves.
- If SaveHalla cannot read all saves and you have two files of one game, it no longer uploads the save of one file
  as if the other file had none.
- The first sync no longer reads the saves of an emulator that is open. It tries again until you close the emulator.
- If another app uploaded an Xbox save in a form that SaveHalla cannot use, SaveHalla now tells you what to do and
  does not change the save on the device.

Restores that stopped before they were complete:

- If Android stops a sync while SaveHalla writes a save, for example because the Wi-Fi goes, SaveHalla now completes
  that save first. Before, the old save could replace what you played after that. The save that you played stayed
  in "Older saves".
- SaveHalla now puts the old save back without a network too, and also if the emulator is off or if RomM refuses the
  sign-in.
- If SaveHalla can put back only some files of the old save, it puts back the others at the next sync. Before, it
  could keep and upload a mix of the two saves.
- If SaveHalla cannot put back the old save, it now tells you why at each sync. If the sync stops after that, the
  next one tells you what happened to the save.
- If you play the game before SaveHalla has put back all files of its old save, SaveHalla keeps your files. It now
  tells you that the save can be a mix, so you can check it.
- While a save waits, a second file of the same game now waits too. Before, SaveHalla could sync the second file as
  if the first had no save.
- If the save is on an SD card that you no longer use, SaveHalla no longer waits for that card. It syncs the game in
  the new folder and tells you where the old save is.
- If you try to restore a save again before SaveHalla has put back the old one, it now tells you to wait for the next
  sync. Before, it told you to play the game.

Questions about saves and games:

- After you restore a backup of a save state, SaveHalla no longer asks you to choose between two saves that you did
  not change.
- If a save changes while SaveHalla downloads another one, it now accepts your first answer to which one to keep.
  Before, it asked again.
- If you choose which save to use in all your emulators while SaveHalla compares them, it no longer forgets your
  answer.
- If you turn off an emulator, SaveHalla no longer counts its open questions about two different saves. The row of
  such a game says that the emulator is off. Before, it showed the save as synced.
- SaveHalla no longer asks you to choose between two entries of one game if only one of them has a file in RomM.
- SaveHalla now reads short regions in file names, such as `(U)`, `(E)` and `(J)`. Before, a Japanese game could
  match the American one in RomM.

RomM and the sign-in:

- If RomM's `http://` address leads to `https://`, SaveHalla now uses `https://`. Before, the sign-in failed, or
  SaveHalla was signed out after it.
- SaveHalla never sends your sign-in or your saves to a different server because of a redirect.
- SaveHalla now stays signed in if a firewall in front of RomM refuses a request.
- You can now paste the address of a page in RomM, such as the sign-in page.
- If you approve the sign-in without a permission that SaveHalla needs, it now tells you which one.
- SaveHalla no longer stops when you sign in after a reset of Android's keystore.
- If you sign in to a different server and the device cannot store the sign-in, SaveHalla now keeps what it knows
  about the old server.
- If RomM has too many requests, SaveHalla now tries again later.
- SaveHalla now reads RomM's list of games again if RomM sends an empty page before the end.
- In Back up only, SaveHalla now tells you if RomM does not list your saves. SaveHalla then cannot find the saves
  that RomM lost.
- If the upload of a disc to RomM stops between two tracks, SaveHalla now sends the other tracks later.
- If RomM has a different file with the same name as your game, the game now shows a note. Before, SaveHalla took it
  for uploaded.

Emulators:

- SaveHalla now finds a RetroArch save in the folder of a different core than the one in the playlist.
- SaveHalla now finds the RetroArch save of a game in a zip file, if the two have different names.
- SaveHalla now reads the settings file of RetroArch in the same way as RetroArch. This includes files that it
  names with `#include`, and the place where newer versions keep the history.
- If DuckStation has more than one memory card with saves of a game, SaveHalla now uses the newest one.
- SaveHalla now finds the game folders that you set in PPSSPP.
- SaveHalla now uses the GCI folder that the settings of one Dolphin game name.
- If DolphinCS has no access to all files, SaveHalla now uses the same save folder as DolphinCS.
- If you chose one save folder for all games in Alpine or Banana Native, SaveHalla now uses the saves in it. Before,
  it used the old saves in the folder of the app. If that folder is not there, SaveHalla now tells you.
- If you chose a save folder in Citron Neo, SaveHalla now finds the users of Citron Neo too.
- If Pocket Native has not moved a save from an older version yet, SaveHalla now leaves that game alone and tells
  you to open Pocket Native.
- If a second content folder is set in XenDroid+, SaveHalla now finds the names of the saves in it.
- While Joey64 changes the format of its data folder, SaveHalla now waits.
- If two emulators name one folder in different ways, SaveHalla now knows that they share it.
- If an emulator has a window on each screen of the device, SaveHalla no longer takes it as closed when only one of
  them closes.
- If SaveHalla cannot read the game folders in the settings of an emulator, it now tells you.
- If SaveHalla cannot read the disc sheet of a game, it now says so. Before, it said that a track was missing.

The root helper:

- Setup now tells you to allow SaveHalla in KernelSU or APatch first. These apps hide root until you do.
- If the root helper does not start, the Status screen, Settings and the notification now show why. The notification
  about a stopped helper says that a tap opens SaveHalla, where you start the helper.
- The Status screen now notices when the root helper stops, also if the notification is off.
- If the root helper cannot read a folder, for example on a damaged SD card, SaveHalla now shows an error. Before, it
  acted as if the folder was empty.
- If the root helper ends while it pauses an emulator that starts, the emulator now continues when the helper starts
  again.
- SaveHalla no longer pauses or waits for a copy of an emulator in a second Android user or a work profile.
- If you uninstall SaveHalla while the root helper runs, the helper now removes the start file and its line in the
  firmware's boot script.

Messages and storage:

- On a small screen, the "Update ready" button is readable again and leaves room for the older saves of a game.
- If the storage of the device is full, SaveHalla now tells you. Before, it closed when you changed a setting or
  answered a question. If a sync stops because of this, SaveHalla tries again.
- If SaveHalla cannot write to the folder for its data, for example because the SD card is full, it now tries again
  every 15 minutes.
- If you change the folder for SaveHalla's data and the file `savehalla.json` in the old folder is gone, your save
  backups now move too. Before, they stayed in the old folder.
- If you restore from a folder with a damaged file, SaveHalla now keeps that file with the ending `.corrupt`.
  Before, it wrote an empty file over it.
- If the clock of the device was ahead and you set it back, SaveHalla now finds new games again at the next sync.
  Before, it waited until the date caught up.
- The Status screen now tells you that two-way sync is paused, also if the emulator has a different note.
- If RomM is out of reach, the Status screen no longer shows a note about an emulator as the reason for a failed
  sync. The first sync no longer shows such a note as a problem.
- You can now open long notifications to read all of their text.
- The ongoing notification no longer stays on an old status after an error.
- If the device has no page to let SaveHalla install updates, SaveHalla now tells you. Before, it closed.

## [0.1.0-beta.1] - 2027-01-02

### Added

- SaveHalla now supports 3comp. Azahar and 3comp can use the same save.
- SaveHalla now supports Alpine, Citra MMJ, Citron Neo, EmuCoreX, Fractal, Lemon, melonDS,
  NetherSX2-Turnip, RPCSX, Valhall Native, X360 Mobile and Xbox-Mali.
- SaveHalla now supports Flycast, Gopher64, Joey64, Lemuroid and SeedlessDS.
- SaveHalla now supports Pocket Native and ctrnative, which can use the same save as Azahar and 3comp.
- SaveHalla now supports Mario Kart Wii, New Super Mario Bros. Wii and Super Smash Bros. Brawl in WiiDS, which
  can use the same save as Dolphin.
- SaveHalla now supports Play!, PICO-8, ScummVM and Vita Native.
- SaveHalla now supports X1 BOX, which can use the same save as hakuX.
- Banana Native can now use the same save as Eden and your other Switch emulators.
- SaveHalla now supports PokeDaisy. Its games can use the same saves as your other emulators for those systems.
- SaveHalla now supports Super Mario Galaxy, Super Mario Sunshine, Mario Kart: Double Dash!!, Pokémon XD,
  Pokémon Colosseum and Animal Crossing: City Folk in WiiDS.
- Lemuroid and the cores of RetroArch can use the same Game Boy, Game Boy Color and Game Boy Advance saves.
- Gopher64, Joey64, Lemuroid and the Mupen64Plus-Next core of RetroArch can use the same Nintendo 64 save.
- SaveHalla now finds Eden Nightly, PPSSPP Legacy and RetroArch XR.
- The app with the package name `com.miHoYo.Yuanshen` can be Eden, Lemon or a game. SaveHalla now uses the name
  that Android shows to find which one it is.

### Changed

- If more than one of your emulators can play a game that has no save, SaveHalla now names all of them.
- In Back up only, each emulator now has its own slot in RomM. The slot has the name of the device and the
  package name of the emulator. Your older saves stay in RomM and in "Older saves".
- "Use in another emulator" now selects only the emulators without a save. To replace the save of an emulator,
  select it.
- If your emulators have different saves of a game, you can now choose "Keep them separate".
- An emulator now gets only the save states that it made, or that an emulator it can share states with made.

### Fixed

- SaveHalla now finds the saves of Cemu if you moved its `mlc01` folder.
- The clock and icons at the top of the screen are now light in Android's light theme too, so you can read
  them on SaveHalla's dark screens.
- While a console's line has the focus on the Status screen, the button list now says that A opens or closes
  it. The line also shows that it has the focus after you touch it.
- If you keep the saves of a game the same in two emulators, SaveHalla no longer sends one save to RomM from
  both of them.
- If you turn off or remove an emulator, SaveHalla no longer asks which RomM game its games are.
- SaveHalla no longer shows the update and DLC packages of a PS3 game as more games. Before, a game and its
  update could both upload the same save.
- If a download to a shared memory card fails, SaveHalla puts the card back. It no longer asks which save to
  keep for the other games on that card.
- If SaveHalla cannot read a file of one hakuX game, it now skips only that game and shows an error for it.
  Before, the sync of all hakuX games stopped.
- If two emulators use one memory card folder that you set in them, SaveHalla now knows that they share it. It
  no longer syncs one of them while the other runs.
- If the SD card with the save folder of WatermelonDS or melonDS is out, SaveHalla now tells you. Before, it
  acted as if there were no saves.
- If a restore stops and you then take the SD card out, SaveHalla now waits for the card and puts the save back.
- If you choose a new, empty save folder in Eden, SaveHalla now uses that folder immediately.
- The Status screen now shows all notes of an emulator. Before, it showed only the first one.
- If SaveHalla cannot copy a save that you keep the same in your emulators, the Status screen now shows
  "Copy failed" and the reason.
- If you save in an emulator while SaveHalla copies a save to it, SaveHalla keeps the save that you made.
- SaveHalla can now copy the saves of more than one game to the same memory card in one run.
- If you turn off an emulator, SaveHalla still keeps the saves in your other emulators the same.
- If a game gets its newest save from RomM when it starts, SaveHalla no longer asks which save to continue with.
- On Wi-Fi without internet, SaveHalla now copies saves between your emulators too.
- If you turn off an emulator, the Status screen no longer shows its games as "Waiting to sync" in another
  emulator that has no save of them.
- The text about Back up only mode now says that a save on the device also changes if you use a save in another
  emulator.
- SaveHalla can now update itself on all versions of Android 13. Version 0.1.0-alpha.13 cannot install this
  update on the first versions of Android 13. If "Update" fails there, install the APK from GitHub one time.
- If automatic updates are on but Android does not let SaveHalla install apps, Settings now tells you. Before,
  no update came and SaveHalla did not say why.
- If you do not answer the question of Android about an update, SaveHalla now waits 1 minute, not 3, before it
  syncs again.
- SaveHalla now waits 5 seconds after you close an emulator before it writes a save there, so the emulator can
  complete its own save.
- SaveHalla no longer holds a full hakuX save in memory, so large saves do not fill the memory.

## [0.1.0-alpha.13] - 2027-01-01

### Added

- SaveHalla can now update itself. In Settings, "Check now" looks for a new version, and SaveHalla shows
  you what changed before you install it. SaveHalla also looks once a day, and shows "Update ready" on the
  Status screen.
- If you turn on Automatic updates in Settings, SaveHalla installs new versions without a question when no
  emulator runs. It then shows you what changed.
- "Use in another emulator" copies a game's save to your other emulators that can use it. Thus you can
  try the game in another emulator and continue where you stopped. Press R1 on the Status screen to open it.
- "Keep the saves the same" gives each new save of a game to all these emulators after you close one of
  them. "Same save in all emulators" on the Emulators screen does this for all games. SaveHalla keeps a
  backup of each save that it replaces.

### Fixed

- Android can keep an emulator in memory for hours after you close it. SaveHalla thought that it was still
  open, so downloads and restores had to wait. SaveHalla now ends what is left of the emulator before it
  writes a save. The emulator then loads that save at its next start.
- If an emulator stopped and Android immediately started it again without the game, SaveHalla did not see that
  the game was closed. SaveHalla now uploads the save a few seconds later.
- While SaveHalla only looks for new saves, the Status screen no longer says that it uploads games.

## [0.1.0-alpha.12] - 2026-12-31

### Added

- "Turn on all" turns on every emulator at once, during setup and on the Emulators screen.
- If SaveHalla cannot tell which RetroArch core plays a game, it now asks you. You can choose from the
  cores that you have for the system, for one game or for all games of the system.
- The Details button of a game shows how SaveHalla found the game in RomM and where its save, save
  states and game file are. It also shows the emulator's version or core, and the last sync.

### Changed

- Older saves now open on the second screen, or beside the list on a device with one screen. You can
  use the gamepad to select a save and restore it.
- A game now shows the time of its latest save and of its latest save state, for this device and for
  RomM. Before, a game with only a save state showed "No save".
- If only RomM has a save of a game, the game shows "Only in RomM" and tells you how to get the save.
  Before, it showed "Waiting to sync", and could show one time for each emulator.
- A save that waits to sync now gives the reason.
- X goes to the next question only if there is a question.

### Removed

- L1 and R1 no longer go to a different console.

### Fixed

- SaveHalla can now sync more RetroArch games that you have not played since you installed SaveHalla.
  It finds the core from the save's folder or RetroArch's play time logs, or uses the only installed
  core for the system.
- RetroArch games without a RetroArch save are no longer in the list of games that are not backed up.
- Dreamcast, Sega CD and Saturn games in RetroArch can share one memory card. For a save on it that has no
  known game, SaveHalla now asks you which game it is from, and then backs it up.
- If root access is denied, SaveHalla now tells you what to do in Magisk 31.1 and newer. These versions do
  not ask you. You must turn on SaveHalla on Magisk's Superuser page.
- SaveHalla now uploads each save with the time that you last played and the name of the emulator. Thus the
  question about two saves shows the correct date for a save from a different device.
- If you gave a game its own memory card file in Dolphin's settings for the game, SaveHalla now backs up
  that card.
- XenDroid's profile files no longer count as a save of a game, such as Halo 3.

## [0.1.0-alpha.11] - 2026-12-31

### Added

- You can search for a game on the Status screen. You can also show only the games that synced last,
  the questions, or the games that are not backed up.
- L1 and R1 go to the previous and the next console.

### Changed

- The Status screen now has all your games, so the Games screen is gone. The consoles are in order of
  their company and their year, and they are closed until you open them. Each game takes one line.
- If SaveHalla cannot back up a game, its line says why in short. The details give the full reason.
- To see the older saves of a game and the backups on the device, and to restore one, press A on the
  game or choose Older saves in its details. Before, they were under Versions on the Games screen.
- The marks at the end of a line are now a handheld and a cloud, for this device and RomM.
- The text in the app is clearer. It uses "older saves" for the saves in RomM and "backups" for the
  ones that SaveHalla made on the device.

### Fixed

- SaveHalla listed many Switch updates and DLC as games that it cannot back up. It now reads the ID
  from the file, so it can tell them from games. This also finds the ID of more games, for example of
  cartridge files (`.xci`).
- The number of games that are not backed up was different on the Status screen and the Games screen.

## [0.1.0-alpha.10] - 2026-12-31

### Added

- During the first sync, you now see how much of RomM's list of games SaveHalla has read.
- SaveHalla can now find the ID of an encrypted Switch game when the name of its file does not give it.
  It reads the game with the key file that you gave Eden or Peanuts Native. It uses only the key for
  game headers from that file, and does not store or send that key.

### Changed

- The Status screen now lists all games that synced. Before, it showed only the 20 newest. The games
  are in groups by console, which you can open and close. Each group shows if its saves are in RomM,
  and each game shows its emulator.
- The Games screen has the same groups by console.
- The first sync is faster with a large RomM library. All emulators now share one read of RomM's list
  of games, which runs at the same time as the scan of your game folders.
- SaveHalla reads the memory cards of NetherSX2 and other emulators faster if the card is in the
  emulator's private folder.
- The scan of the game folders skips `downloaded_media` and `dev_flash` folders. These can have many
  thousands of files, but no games.

### Fixed

- Android stopped the first sync after 3 minutes, and SaveHalla then started some steps again. Now the
  first sync continues, and a notification shows while it runs.
- SaveHalla showed NetherSX2 as "NetherSX2 and ARMSX2". They are different apps with their own saves,
  and each now has its own name. This also applies to Eden Duo, Azahar RF, DolphinCS and Vita3K+.

## [0.1.0-alpha.9] - 2026-12-31

### Added

- The first sync now shows each emulator with what SaveHalla does for it. For example, you see how many
  files it opened to find the games, and how many saves it checked.

### Changed

- The first sync is faster. SaveHalla scans each game folder once, also when the settings of several
  emulators name it. It also no longer syncs each emulator a second time when the helper starts.
- In Back up only, SaveHalla opens fewer game files to find the games that only RomM has a save of. It
  finds them by the name of the file. Only two-way sync also opens files with a different name, because
  it can copy those saves to the device.
- If RomM has two games with the same ID, SaveHalla uses the one with the same file name and size as
  your file. Before, it read the full file, which took a long time for a large disc.

### Fixed

- With many emulator problems, the red text on the Status screen filled the screen, and you could not
  scroll to your games. Now the problems are in the list. You can open and close them.
- SaveHalla used Switch 2 games as games of Peanuts Native and Eden, which cannot play them. Peanuts
  Native could then show a problem with the save folder of such a game.
- The Games screen showed each game under one emulator only, though its save could be from a different
  one. For example, the games of Peanuts Native were under Asterwake. Now a game has a row under each
  emulator that has a save of it, and its versions are those of that emulator.
  If two emulators use the same save folder for a game, the game has one row with the names of both.
- SaveHalla used the name Peanuts for Peanuts Native.
- When a save is different on the device and in RomM, the question said that SaveHalla keeps a copy
  for 30 days. It said this also when you chose to keep save backups forever.

## [0.1.0-alpha.8] - 2026-12-30

### Added

- You can choose a folder for SaveHalla's settings and save backups. You can then back up this folder
  yourself, and restore the settings and backups after a reset of the device. SaveHalla asks at the
  first start, and you can change your choice in Settings. If you do not choose a folder, the files
  stay in SaveHalla's private folder. Your RomM sign-in always stays there.
- In Settings, you can keep the save backups forever. The default is 30 days.
- The setup now shows the first sync. You see how many files SaveHalla has checked and how many are
  left. Then SaveHalla asks its questions one after the other, so you can answer all of them at once.

### Changed

- When the saves on the device and in RomM are different, the question now tells you more. It names
  the emulator, and it tells you when the date is only the upload date. If the save in RomM came from
  a different emulator on the same device, it shows when you last played there.
- When a sync of a game fails, the Status screen now shows the reason.

### Fixed

- In Peanuts, Asterwake and Banana Native, you can choose a save folder for each game. If that folder
  also held saves of other games, SaveHalla used all of them as the save of one game. A sync could
  then replace or remove the saves of the other games. Now SaveHalla leaves such a folder alone and
  tells you to choose a different one. It also refuses such a save from RomM.
- For some Switch and Wii U games, SaveHalla cannot read the game ID from the file. It then uses the
  ID of the game in RomM, if only one game there has that name. Before, the Games screen could say
  that it cannot tell which saves are of that game.
- On the Games screen, a tap on a filter took some seconds with a large library. Now the list changes
  immediately.
- In Settings, the menu of "Keep previous versions" opened at the left side of the screen. Now it
  opens next to its button.
- SaveHalla refused PS2 save states from RomM, because Android cannot open them as an archive.

## [0.1.0-alpha.7] - 2026-12-30

### Changed

- When you turn on an emulator that is not running, SaveHalla now syncs its saves immediately.
  Before, they waited until you closed the emulator, or until the check every 6 hours.

### Fixed

- WatermelonDS and RetroArch can keep saves in the folder of the games. SaveHalla then opened all
  games in that folder at the first sync, and unpacked each compressed one. With many games, this
  took a long time. Now it opens only the games that have a save.

## [0.1.0-alpha.6] - 2026-12-30

### Changed

- The Status screen no longer says that a sync failed when the saves did sync, but you must check
  something in the emulator. It now shows how many emulators have a problem for you to check.

### Fixed

- Alpha 5 still used updates and DLC of Switch games as games. SaveHalla asked questions about them
  and showed the same conflict many times. This did not occur in our tests, but it did on a device.
- If SaveHalla cannot read the ID of a Switch game's file, it now uses the ID of an update or DLC
  with the same title. Before, the save of such a game was not backed up, or it went to the RomM
  entry of the update. Mario Kart 8 Deluxe is an example.
- If there is no file of the base game, SaveHalla uses one update or DLC file for the save.
- When many emulators sync at the same time, SaveHalla scans your game folders only one time.

## [0.1.0-alpha.5] - 2026-12-30

### Added

- "Look for new games" in the settings reads your game folders and RomM's list of games immediately.
- If SaveHalla finds a save of a RomM game but not the file of the game, the Emulators screen shows
  the name of the game. This does not include RetroArch and WatermelonDS.
- RetroArch, PPSSPP and some other emulators can lose the permission for their save folder, for
  example after a move to a new device. SaveHalla then tells you to choose the folder again.

### Changed

- SaveHalla usually no longer reads large Switch, 3DS, Wii U, PS3 and PS Vita games completely to
  match them with RomM. It uses the title ID, then the name. The first sync of large games is now
  much faster.
- "Upload games RomM doesn't have" sends the small games first.
- When you add a game folder, SaveHalla scans it immediately.
- Versions shows the saves of both sync modes, and the mode of each one. Before, a change of the mode
  hid the older saves.
- The Status screen shows the progress of the first scan of your game folders.
- An emulator that you did not start yet is no longer a failed sync. The Emulators screen tells you
  that SaveHalla cannot find its saves, and to start a game in it.
- If you add a game to RomM, its saves sync at the next sync, if SaveHalla read RomM's list more
  than 15 minutes ago. Before, this could take a day.
- If you have two versions of one emulator, such as Dolphin and DolphinCS, the Emulators screen shows
  the name and the number of games of each app.

### Fixed

- GameCube and Wii games in `.ciso` files: SaveHalla now backs up their saves.
- PPSSPP: SaveHalla now finds the saves if the PPSSPP folder is a folder such as `roms/psp`.
- RetroArch: if RetroArch cannot open its save folder, SaveHalla now finds the saves in the folder that
  RetroArch uses instead, and tells you.
- Peanuts, Asterwake and Banana Native: SaveHalla no longer takes an empty lock file for a save.
- Update and DLC files of Switch games are no longer separate games, and SaveHalla does not upload
  them. SaveHalla needs the file of the base game to back up a save.
- Switch games whose file does not give a title ID: SaveHalla now backs up their saves if the name
  of the file agrees with one RomM game.
- RetroArch: if the SD card with its saves or states is not in the device, SaveHalla waits for the card
  and tells you.
- RetroArch: an old save state in a different folder no longer replaces the newer one in RomM without a
  question.
- `.bin` and `.gz` files that are not discs, such as cache files, are no longer games.
- Dreamcast, Saturn and Sega CD games in `.iso` files are no longer taken for GameCube games.
- SaveHalla no longer crashes when the connection to its helper closes.
- If you turn off an emulator during its sync, SaveHalla sends and writes no more of its saves.
- SaveHalla removes a notification when you answer its question or when the sync is successful again.
- The Status screen shows the first question at the top of the list, and X opens it.
- Sign-in: the keyboard closes after you enter the address, so it no longer covers the answer.
- The check for a newer save at the start of a game no longer runs out of time because SaveHalla
  reads a large file for a different emulator or for an upload.
- The Emulators screen no longer shows "0 games with saves" before SaveHalla has looked.

## [0.1.0-alpha.4] - 2026-12-30

### Fixed

- If SaveHalla stopped during a restore and you then played the game, the next sync could delete your
  new save. SaveHalla now keeps a copy of that save, tells you, and shows the copy on the Versions
  screen.
- DuckStation: a failed restore to a game's own memory card no longer deletes the shared memory card.
- Azahar: the extra data of a 3DS game is now part of its safety copy. A change in the extra data
  alone also starts an upload.
- SaveHalla now copies a shared memory card before it writes the first save of a game to it.
- When you restore a safety copy, SaveHalla no longer removes a memory card that can hold the saves of
  other games.
- If you play a game during a sync, "Use RomM's" no longer replaces the new save. SaveHalla asks you
  again.
- A restore from the Versions screen now completes if you leave the app.
- If the emulator starts during a long restore, SaveHalla stops the restore and puts the old save back.
- SaveHalla now writes safety copies fully to the storage and checks them before use, so a power cut
  cannot damage a save through a damaged copy.
- If an emulator uses a new save folder, SaveHalla no longer uploads the older saves there as the
  newest. It asks you about each save that is different.
- If a game makes a new save because the old one was missing, SaveHalla asks you before it replaces
  the save in RomM.
- "Keep this one" on the popup at the start of a game now applies only to games whose save changed on
  the device. Before, it could replace a newer save in RomM with an older one. If no save changed on
  the device, the button is now "Not now".
- An answer to "Both saves changed" now applies only to the saves that you saw. If a sync finds a
  newer save first, the question changes.
- A save from a different emulator in RomM no longer causes a "Both saves changed" question.
- After a failed upload, SaveHalla no longer takes an old save in RomM for the new one.
- SaveHalla no longer replaces a save state that it cannot read.
- Save states that are the same on the device and in RomM no longer cause a question.
- NetherSX2 and ARMSX2 no longer replace each other's save states on the device. This also applies to
  Dolphin and DolphinCS.
- Two RetroArch cores for one game no longer upload their save states again at each sync.
- If RomM does not list its saves, save states now wait. Before, an upload could replace a newer state.
- If you sign in with a different RomM account, or to a RomM with a new database, SaveHalla now uploads
  your saves again. Before, it could show them as uploaded, or send them to the wrong game.
- In Back up only, SaveHalla now finds saves that RomM lost, and uploads them again.
- If you use two builds of one emulator in Back up only, each build now has its own slot. Before, the
  backups of one build could push out those of the other build.
- If you change the profile of an emulator, SaveHalla now backs up the saves of the new profile.
- If a proxy stops an upload that RomM completed, SaveHalla no longer uploads the same save again and
  pushes out older versions.
- If you move or rename a game and RomM gives it a new entry, SaveHalla now uploads its save to that
  entry.
- With Magisk, KernelSU or APatch, the helper could start without access to the private folders of the
  emulators. SaveHalla could then use the wrong save folder. The helper now starts with full access.
  If Android still hides the folders, SaveHalla tells you.
- If you turn off All files access, SaveHalla now stops each sync of saves in shared storage. Before,
  it could take your saves as missing, and delete them after you turned the access on again.
- SaveHalla now checks directly if an emulator runs before it writes a save. Before, it could miss the
  start of an emulator when the system event log had a gap or was off.
- PCSX2-based emulators: a restore to a folder memory card no longer fails if RomM's save has fewer
  folders.
- After an update or a restart of the helper, SaveHalla now watches all your emulators immediately and
  looks for closes that it missed. Before, the popup at the start of a game could stay off.
- If you leave a game with Home and end the emulator later, SaveHalla now syncs again at the end.
- The check every 6 hours no longer removes an upload that waits for a connection.
- On Android 15 and later, the popup at the start of a game now closes in less than 15 seconds. Before,
  Android could stop the emulator while the popup was open.
- If an emulator still runs in the background, SaveHalla no longer writes RomM's save when you start a
  game. The emulator could replace that save with the old one. A notification tells you to close it.
- The popup at the start of a game ignores a button press in its first moments, so a press for the
  emulator is no longer an answer.
- SaveHalla no longer writes a save while another build of the emulator uses the same save folder.
- The popup at the start of a game now also finds saves of games that you never played on this device.
- RetroArch: if a shared Dreamcast, Sega CD or Saturn memory card has saves of an unknown game, Games now
  shows their names. Before, SaveHalla left them out without a message.
- RetroArch: Sega CD and Saturn games without a save no longer show as failed.
- RetroArch: two-way sync now works if saves and states are on two different storage volumes.
- RetroArch: SaveHalla now finds the history in the folder that you choose in RetroArch.
- DuckStation: a save from RomM for a game with a revision in its file name now goes to the card that
  DuckStation opens. If more than one card has saves of a game, SaveHalla uses the correct card.
- The Status screen now also counts RetroArch games without a known core as not backed up.
- A damaged memory card no longer stops the backup of the emulator's other games.
- A failed restore from the Versions screen no longer shows as a failed sync until the next upload.
- If a hack has the same game ID as the original game and only the original is in RomM, SaveHalla now
  finds the original.
- Setup and Settings now say that RomM keeps only one copy of each save state.
- hakuX: the first download after an update from 0.1.0-alpha.2 no longer asks a question.

### Security

- An app that gives its process the name of an emulator can no longer make SaveHalla take the emulator
  as running.
- The helper no longer accepts an app that was installed in the place of SaveHalla after an uninstall.
- A save folder setting with `..` after a system link can no longer lead to SaveHalla's own folder.
- Releases also have SLSA provenance, `savehalla-<version>.apk.intoto.jsonl`, a signed record of
  the workflow, commit and tag that built the APK. The README says how to check it.

## [0.1.0-alpha.3] - 2026-12-26

### Added

- RetroArch cartridge games in a `.zip` or `.7z` are found, matched and synced.
- RetroArch's core options are read, so saves on per-game and shared memory cards are found.
- Nightly and optimized Eden builds, and the Play Store and nightly builds of WatermelonDS.
- The Status screen says when Dolphin has saves on a memory card in slot B, or Peanuts, Asterwake or
  Banana Native has saves of a second user. SaveHalla doesn't back those up.
- The Versions screen lists the safety copies SaveHalla kept of a game's saves and save states, and
  can put one back, even while RomM can't be reached.

### Changed

- A first sync no longer reads your whole collection. SaveHalla starts from the saves on the device
  and in RomM, and opens only the game files it needs to match them.
- The Games screen and the game counts show only games with a save on the device or in RomM, and
  "Upload games RomM doesn't have" sends only those.
- When two of your files match one RomM game, such as a game and a hack of it, only the surest match
  syncs. If SaveHalla can't tell which that is, it asks you, and neither syncs until you pick.
  Before, one file's save could replace the other's.
- If RomM's newest save is older than the one a device last synced, as after RomM is restored from
  a backup, SaveHalla asks which to keep. Before, it copied the older save to the device.
- The discs of a game kept as separate files, such as `Game (Disc 1).chd` and `Game (Disc 2).chd`,
  sync as one game. Before, the later discs' saves were left out, and DuckStation asked about disc 2
  at every launch.
- The Versions screen lists only the saves the game's emulator can read. Before, saves of the same
  game from another emulator were listed too, and could be restored into the wrong one.

### Fixed

- DuckStation: a shared memory card, a card with its own name and moved save folders are found.
  SaveHalla read them from a file DuckStation doesn't have on Android.
- NetherSX2: cards with their own names, game folders, and a card picked for one game are found.
- RetroArch: games opened through Android's folder picker no longer say to play them once first.
- A save file that gets shorter while SaveHalla copies it stops the copy, so a safety copy is never
  incomplete without a word.
- Dreamcast discs and PlayStation cue sheets that name their tracks without quotes are listed as one
  game, without an entry for each track.
- The Emulators screen shows RetroArch's own folder after a sync that was cut off, instead of a core's.
- PPSSPP: saves are found when the folder picked in PPSSPP is itself named `PSP`.
- DolphinCS: saves are found when its folder is set to internal storage or the SD card.
- Dolphin: a second memory card file, which Dolphin makes for games that need a small card, no longer
  stops the sync. A Wii folder set for one game is read, and so are states of WiiWare and Virtual
  Console games.
- RetroArch: Dreamcast saves are read from the system folder, where Flycast keeps them, and Nintendo 64
  saves of Mupen64Plus-Next from the folder it uses.
- Eden: game folders picked on an SD card are scanned, and the newer save folders are read.
- WatermelonDS: saves of games opened from a frontend are found in the app's own folder.
- Peanuts: a game whose save is still in the app's folder is synced from there while a saves folder is
  set. Before, that save was missed.
- ARMSX2: a memory card picked for one game counts right away, without waiting for the game to start.
- Lime3DS: the save folder of builds from before Azahar is found.
- An answer to "Both saves changed" now counts only for the two saves you were asked about. If
  RomM gets another save, or you play on after choosing RomM's, SaveHalla asks again.
- A restore cut off by a crash or a restart is undone on the next sync, and files it had added are
  removed. Before, a half-written save could stay and be uploaded.
- SaveHalla checks again that the emulator is closed right before it writes a save, and a sync, a
  launch check and a restore of one emulator no longer run at the same time.
- A save state made while a sync was running is no longer replaced by RomM's.
- A save made while SaveHalla was still copying other games to the device is now uploaded.
- Holding A on the Status screen no longer answers the question it opens.
- A download that isn't the size RomM listed is refused before anything is replaced, and so is an
  Xbox save with no files in it.
- When the save on the device and the one in RomM are the same, the first sync no longer asks which
  to keep.
- A save state RomM lists without a hash is no longer downloaded on every sync.
- A failed write no longer leaves a part file among the saves.
- Safety copies made while the device's clock was wrong are no longer deleted once it's set.
- A restore that stopped partway now says the save is damaged until the next sync, and starts that
  sync. Before, the message said the save was unchanged.
- Restoring the save that a sync had replaced now uploads it, so your other devices get it. Before,
  the screen said it was restored, but RomM kept the other one.
- hakuX no longer asks "Both saves changed" about a game you haven't played since the last sync, and
  two emulators for the same system no longer do that to each other's games.
- Save states with the same slot number but made by different versions of a game or emulator are all
  backed up, and one no longer replaces another.
- Empty folders in a save are backed up and restored. Mario Kart 7 calls its save corrupted without
  them.
- A save kept on a Sega CD or Saturn backup cartridge, or on a second Dreamcast memory unit, goes
  back where it was. Before, it went to the console's own memory.
- A game's first PlayStation save from RomM gets the card name DuckStation looks for. If SaveHalla
  can't tell the name, it asks you to save once in the game first.
- Memory cards moved to shared storage can be read while the emulator's own folder is in
  `Android/data`. Before, that emulator didn't sync.
- `Game.v2.srm` no longer counts as a save of `Game.gba`.
- SaveHalla asks for a profile only when the emulator has more than one, asks again if the one you
  picked is gone, and stops asking once the question is settled.
- A game that two emulators play shows each one's own status, and "Upload now" uploads from the one
  you chose.
- "Every save is in RomM" no longer shows while a sync waits for a connection, as after playing
  offline, or while some games can't be backed up. The Status screen says how many are left out and
  the Games screen says why, such as a game file whose ID SaveHalla can't read.
- An emulator whose save folder SaveHalla can't find or reach is reported on the Status screen.
  Before, its sync ended as if there was nothing to back up.
- When an emulator's settings file is damaged or names a folder SaveHalla can't reach, the sync stops
  and says so. Before, it used the emulator's default folder.
- Save files that are found but can't be backed up are reported on the game.
- A save state that syncs no longer hides an error about the game's save, or the other way around.
- A game file that couldn't be read or told apart is looked at again at the next scan, and after an
  update. A folder that can't be read for a moment no longer drops its games from the list.
- When a game can't be uploaded, the Games screen says why. A disc track that has gone missing is no
  longer sent as an empty file.
- An upload whose answer from RomM can't be read is no longer taken for done when RomM only has the
  save from before it.
- The RomM time on the Status screen counts downloads too. It said "No copy" for a save that had only
  ever come from RomM.
- If the helper can't change which emulators it watches or whether it starts at boot, a notification
  says so.
- "Both saves changed" says what happens to the copy you don't keep. For a save state, keeping this
  device's replaces the one in RomM for good.
- Closing a game or choosing "Upload now" syncs at once when an earlier sync is waiting to try again.
  After RomM had been out of reach for a while, that wait could be hours.
- Large games no longer fail to upload because RomM takes more than 10 seconds to put the file
  together, and large saves aren't sent again and again for the same reason. A game file RomM already
  has counts as sent.
- Android no longer stops a large game's upload after about 10 minutes. If one is stopped anyway, the
  other games go first next time.
- The first scan of a large library goes on where it stopped instead of starting over.
- After root was denied once, allowing it in the root manager is enough. Before, SaveHalla had to be
  restarted too.
- A helper that didn't start is tried again, after a restart as well, with longer waits between tries.
- Signing out of two-way sync also stops emulators from being paused as they start.
- "Which game is this?" notifies once for each game.
- A sync that stops with an error no longer cancels the syncs waiting behind it.
- A finished upload no longer moves the selection on the Status screen to another game.
- Changing the address or closing the screen ends a sign-in that is still under way, and a closed list
  of versions no longer opens again.
- Tapping a notification brings the open screen forward instead of adding a second one.
- An emulator that has been running for a while is no longer paused because its start was seen late.
  The helper also goes back to Android's event log after losing it.

### Security

- While syncing an emulator, the helper reaches only that emulator's folders. Before, one emulator's
  settings or a link in its folder could lead a sync into another supported emulator's files.
- Another app can no longer make up entries of Android's event log that the helper believes, such as
  an emulator closing.
- The start file for Run script as Root is made anew each time and deleted once the helper runs, so
  other apps have less time to change it.
- The helper ends within a minute after SaveHalla is uninstalled.
- A path with `..` in an emulator's settings can't point SaveHalla at its own files.
- If another app uses the helper's name, SaveHalla says which one. Before, it said only that the helper
  didn't answer.
- Signing in to another RomM server stops the syncs still running for the old one first. Before, one
  could send the new server's token to the old server.

## [0.1.0-alpha.2] - 2026-12-24

### Added

- RetroArch and WatermelonDS games get the launch check, and their older versions can be put back
  from the Games screen, into the folder each game saves to.

### Security

- The root helper ignores process lines in the system event log unless the system wrote them, and
  pauses a process at launch only if it really is the emulator. Any app can write to that log, so
  before this an app could get the helper to pause any process for up to a minute, or make
  SaveHalla think a running emulator had closed.
- The root helper serves only the emulators SaveHalla has a definition for. Before, a package name
  such as `..` sent to it could open folders far outside the emulators', such as `/data/system`.
- The root helper reads and writes through folders it has opened, so an emulator that swaps one of
  its folders for a link mid-request can't make it write or read somewhere else. A pipe left in
  a save folder no longer stalls a sync.
- An address typed without `https://` or `http://` that gets no answer over https now asks before
  trying http. Before, SaveHalla moved to http without a word, so the sign-in could cross the
  network unencrypted.
- A pulled save that can't be given the emulator's owner, label or file time now fails and leaves
  the old save in place. Before, the failure was only logged, and the emulator could be left with
  a save it couldn't open. SD cards, which keep no owners, still take the save.
- Release APKs also carry a Sigstore signature, `savehalla-<version>.apk.sigstore.json`, which
  shows the APK came from this repository's release workflow. The README says how to check it.
- The build uses fixed versions of libraries its tools bring in that had published advisories,
  among them Logback, Guava and Bouncy Castle. None of them was ever in the APK.
- The helper's message reader and the readers of emulator settings files are fuzzed on every
  pull request that changes them.

### Changed

- In backup only, each device's saves go to a slot named after the device plus the start of its
  RomM device ID, such as "AYN Thor (1a2b3c4d)". Two devices with the same name used to share a slot,
  and RomM's cleanup of old versions removed one device's backups as the other uploaded. Versions
  still lists backups in the old slot.
- The Off choice of Keep previous versions is now called No limit, and its help says what it does:
  RomM keeps every save of each game, up to its own limit. Before, the help said RomM kept only
  the newest.

### Fixed

- A folder link with a broken `%` escape in an emulator's settings now counts as naming no folder,
  as an unreadable setting does. Before, it made reading that emulator's settings fail.
- A save folder that an emulator's settings keep in a set of folders is read. Android writes these
  files indented, and the indenting ended up in the folder's path, so SaveHalla found no saves.
- A web page sent in place of a save, as a sign-in page in front of RomM can send, is no longer
  written over the game's save. The game shows an error, and the next sync tries again.
- ARMSX1 memory cards are found in the data folder you picked in its setup, such as one on an SD
  card.
- A folder picked under Documents in Android's file picker is read as the Documents folder it is.
- XenDroid saves are found after the content folder is moved in its settings, or kept in a second
  content folder such as one on an SD card.
- ARMSX2 saves are found in the system folder you picked in its setup, using the memory card names
  and game folders from ARMSX2's own settings. NetherSX2 and ARMSX2 memory cards and save states
  are found after you move their folders, and a game's own memory card, picked in its settings or
  given by ARMSX2's per-game cards, is used for that game.
- DuckStation memory cards and save states are found after you move their folders or name a
  shared card in its settings, and a game's own card type and shared card are used for that game.
- RetroArch saves and states are found after a core, content folder or game override moves their
  folder.
- Dolphin's Wii saves are found after you pick a Wii NAND Root in its settings, and its memory
  card or GCI folder after you move them in Dolphin.ini. A game's own slot A setting is used for
  that game, and an old install that still keeps its data in dolphin-emu is found.
- Eden and Eden Duo saves are found after you move the save folder or the NAND folder in Eden's
  settings.
- When RomM turns down a sign-in, setup shows what RomM said. Before, every refusal read as
  RomM being out of reach.
- A dropped connection while setup waits for you to approve the sign-in no longer ends it.
  SaveHalla keeps asking until the code runs out.
- A damaged token file no longer makes every RomM call fail; SaveHalla asks you to sign in again.
  A keystore that isn't ready yet is tried again later and no longer signs you out.
- A game only matches a RomM ROM by hash on its own platform, so its saves don't go to a game on
  another platform that shares the file.
- Changing a setting, watching an emulator or picking a game folder no longer writes to storage on
  the screen's own thread, which could make the screen stutter on a slow card.
- Leaving the sign-in or Versions screen stops the RomM calls it started.
- With notifications turned off, Status says so and offers a button to turn them on. Before,
  SaveHalla's notices about games that need you were dropped without a word.
- A save RomM accepted, but whose answer arrived garbled, counts as uploaded. Before, it was sent
  again on the next sync, and in two-way sync it could show up as a conflict with itself.
- When a save from RomM can't be written to this device, as on a full card, the game says so.
  Before, it said RomM couldn't be reached and tried again over and over.
- Signing in again backs up the emulators you closed while RomM wasn't accepting the sign-in.
  Before, those waited for the six-hourly check.
- A setting changed while the helper was starting, such as during the root prompt, reaches the
  helper. Before, the helper kept the emulators it watched before the change.
- The six-hourly check skips an emulator that is open. Before, when SaveHalla's status service
  wasn't running, it could back up a save the emulator was halfway through writing.
- When the helper doesn't answer or fails to start, the backup of an emulator you just closed is
  tried again soon. Before, it waited for the six-hourly check.
- When a save folder holds more than 20,000 files, or some SaveHalla can't open, two-way sync and
  the launch check pause for that emulator and the status says why. Before, the files past the cut
  looked like missing saves, and RomM's copies could be pulled over them.
- One game file SaveHalla can't read no longer stops every backup; it is skipped until it can be
  read. A game folder that can't be read, such as an SD card that's out, keeps its games, and
  Settings says the folder can't be read.
- A full or read-only card no longer leaves a pull stuck making a folder for its safety copy.
- A memory card SaveHalla can't read no longer counts as a card with no saves. A read that fails
  for a moment stops the sync until next time. A damaged card gets a note on Status, the other
  games still back up, and two-way sync pulls nothing for that emulator until the card reads again.
- A newly watched emulator's games match RomM's on its first sync. Before, they could wait up to a
  day for SaveHalla to read RomM's games for that platform.
- The Emulators screen counts Banana Native's games, and the Games screen lists them under Banana
  Native. Before, it showed 0 games and grouped them under another Switch emulator.
- Signing out stops the job that sends RomM the games it lacks. Before, it went on calling RomM.
- When RomM stops accepting this device's sign-in, a game's Versions screen says to sign in again.
  Before, it said RomM couldn't be reached.
- When SaveHalla's settings or its record of what's synced are damaged, it goes back to the copy
  from its last good save instead of starting over. When there is no such copy, a notification
  says what started over. Before, a damaged settings file sent you back to setup with no word why.
- Settings and records written by a newer version of SaveHalla load in an older one. Before, a
  value the older version didn't know reset the whole file.
- When an older version can't go back because the save on the device changed since the last sync,
  SaveHalla says so. It used to say the emulator doesn't list the game.
- A save state pulled from RomM is checked against RomM's hash before it's written, so a web page
  sent in its place (by a proxy's sign-in screen, say) no longer replaces the state on the device.
- A game matched to another RomM ROM, by a new "Which game" answer or a re-import, uploads its save
  to the new ROM on the next sync. In back-up-only mode it used to wait until the save changed again.
- Two-way sync checks before each download that the emulator still isn't running. If you start a
  game while saves come down, the rest wait for it to close, so the game never reads a half-restored
  set.
- A backup that runs while a launch pull restores the same save no longer overwrites the restore's
  record of the save, which used to make the next sync see changes that weren't there.
- When RomM signs SaveHalla out or asks it to retry during a RetroArch sync, the other cores stop
  too, instead of making the same failing calls.
- The launch question about RomM's newer save now closes in time to leave the download and restore
  15 seconds of the hold on the emulator. A pull doesn't start writing once the emulator runs, or
  when less than 5 seconds of the hold are left, so a save isn't replaced under a game that has
  started. A pull at launch that fails waits as a conflict with a notification, and when RomM has
  signed this device out, SaveHalla says so.
- When Android won't let SaveHalla show the launch question, RomM's newer saves wait as conflicts
  with a notification. Before, they were dropped and the game started on the older save each time.
- A choice you made on the "Both saves changed" screen that couldn't be carried out is kept for the
  next sync, and the game shows as failed on the Status screen until it goes through. Before, the
  choice was dropped and you were asked again with no explanation. A choice whose save or state
  came down is used up, even when the rest of the sync waits for the game to close, so it can't
  bring RomM's copy down again over what you save next. A helper that stops mid-pull now makes the sync try again
  later instead of marking each game as failed.
- In two-way sync, when RomM answers but won't list its saves, backups still go up and the Status
  screen says why. Before, SaveHalla kept retrying and nothing went up. Errors that will come back
  the same, such as a save that's too large for RomM, are no longer retried either.
- In two-way sync, a save you changed that couldn't go up, or that needs an answer, is no longer
  forgotten when a state comes down from RomM in the same sync.
- In two-way sync, RetroArch and WatermelonDS states no longer upload again on every close when
  nothing changed, and states saved on another device now come down to this one.
- SaveHalla scans every game folder Azahar RF has for games, not only the first one.
  The README now names Azahar RF among the supported emulators.
- Two emulators that play the same game file, such as Azahar and Azahar RF, each keep their own
  record of its save. Two-way sync no longer pulls one emulator's save into the other or reports
  conflicts that aren't there.
- A sync no longer releases an emulator that SaveHalla is holding at launch to check RomM for a
  newer save, so that check now runs every time.
- When a sync stops on an error, SaveHalla notes why, sends a notification the first time that
  reason comes up, and tries again if the cause was storage or the connection to RomM. Before, the
  job ended without a trace.
- A state file that can't be read no longer stops the other games' backups. Its game is marked as
  failed until the state uploads.
- The Status headline says how many backups failed, with the reason under it when a whole emulator's
  sync stopped. Failed games stay in the list however old they are, and an emulator you stop
  watching no longer counts. Every new backup error sends a notification, not only RomM's refusals.
- A restore from RomM that stops partway always puts the save from before it back. If even that
  fails, the game isn't backed up until the next sync has put that save back, so a half-written save
  can't reach RomM. If you've played and saved in the meantime, your new save stays.
- The root helper answers a request that fails with an error instead of shutting down, and a link
  to a removed folder no longer stops it. If the helper does crash, it first lets any emulator it
  was holding at launch run again.
- An error during the launch check, such as a pull from RomM failing, no longer crashes the app or
  leaves the emulator paused; the game starts with the save on this device.
- A save folder SaveHalla isn't allowed to read, or an SD card that was taken out, now shows as a
  failed backup with a notification instead of being skipped as if the emulator had no saves. When
  an emulator's settings point to a folder that's gone, or can't be read, SaveHalla no longer falls
  back to the default folder.
- The same goes for saves an emulator's settings keep on an SD card that's out, such as a Peanuts
  save folder or a moved memory card folder. Before, they counted as no saves.
- The Versions list and the conflict screen name the device a save in RomM came from. RomM doesn't
  let one device look up another, so the list showed the other device's ID and the conflict screen
  left the name out.
- A sync that can't reach RomM before SaveHalla has read RomM's games for that emulator is tried
  again. Before, every game looked missing from RomM, nothing uploaded, and the save waited until
  the emulator closed again. This could happen on the first sync after setup.
- SaveHalla signs out and tells you when RomM refuses its sign-in before any upload, as when it
  reads RomM's games. Before, the sync just stopped.
- The Status headline says when All files access is off, with a button to turn it back on.
- Pulled saves are flushed to storage before they replace the old ones, so a power cut right
  after a pull can't leave an empty save.
- A save that an emulator cut short while SaveHalla was reading it no longer makes the read loop
  forever or reaches RomM cut short: the read fails instead. Calls to the root helper give up
  after 30 seconds, or two minutes for a whole folder, instead of waiting until Android stops the
  sync, and a helper that stops taking requests is disconnected, so the calls behind it don't
  wait for good.
- An emulator closing while SaveHalla was busy is no longer missed: the helper keeps the newest
  events when they pile up, keeps reading the event log after a few restarts spread over days,
  and tries a wake-up that failed once more.
- The Status screen no longer says every save is in RomM before it knows the helper is running.
  It asks the helper when it opens, and a helper that fails to start at boot says so with a
  notification.
- An emulator with more than one profile now counts as a question in the Status headline and sends a
  notification, and picking the profile under Emulators starts its backup right away. Before, its
  backups stopped with no sign. The headline now says "questions" since not every one is about a game.
- Signing in to a different RomM server forgets the old server's games, which-game answers and sync
  records, so saves go to the right games on the new server from the first sync. Watched emulators
  and folders stay.

## [0.1.0-alpha.1] - 2026-12-24

### Added

- Signing in to RomM with a code you approve on a phone or computer, from a link or a
  QR code. The RomM address is the only thing you type on the device.
- A root helper that reads saves from emulators' private folders. SaveHalla starts it
  with su (Magisk, KernelSU or APatch), the AYN Thor's root service, or a handheld's
  Run script as Root menu, and starts it again after a restart.
- Backing up saves and save states to RomM when you close a game, for Dolphin, Eden,
  Azahar, DuckStation, ARMSX1, NetherSX2 and ARMSX2, PPSSPP, Vita3K, aPS3e, ARMSX3,
  Cemu, hakuX, XenDroid, Peanuts, Asterwake, Banana Native, WatermelonDS and
  RetroArch.
- Two-way sync, which you can turn on in Settings. It brings newer saves from RomM
  back to the device, asks when you start a game whose newer save is in RomM, and asks
  which save to keep when both changed. Saves it replaces stay on the device for 30
  days.
- Writing one game's save into a shared memory card without changing the other games'
  saves on it.
- Matching each game file to a RomM game by file hash, game ID or title, and asking
  which game it is when more than one fits.
- A Versions screen that lists a game's earlier saves in RomM and restores any of
  them, and a setting for how many versions to keep.
- Uploading games RomM doesn't have, so their saves can sync once RomM adds them.
- Finding saves in folders that emulator settings move, such as DolphinCS's data
  folder, Peanuts' global and per-game save folders and WatermelonDS's save folder,
  and scanning the game folders that emulators' settings name.
- Leaving RetroArch alone when its own cloud sync already sends its saves to RomM.
- Status, Games, Emulators and Settings screens that work with a gamepad. On the AYN
  Thor, the selected game's details move to the bottom screen.
- A notification that always shows whether every save is in RomM, or that only appears
  when something needs you.

[Unreleased]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-beta.3...HEAD
[0.1.0-beta.3]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-beta.2...v0.1.0-beta.3
[0.1.0-beta.2]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-beta.1...v0.1.0-beta.2
[0.1.0-beta.1]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.13...v0.1.0-beta.1
[0.1.0-alpha.13]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.12...v0.1.0-alpha.13
[0.1.0-alpha.12]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.11...v0.1.0-alpha.12
[0.1.0-alpha.11]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.10...v0.1.0-alpha.11
[0.1.0-alpha.10]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.9...v0.1.0-alpha.10
[0.1.0-alpha.9]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.8...v0.1.0-alpha.9
[0.1.0-alpha.8]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.7...v0.1.0-alpha.8
[0.1.0-alpha.7]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.6...v0.1.0-alpha.7
[0.1.0-alpha.6]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.5...v0.1.0-alpha.6
[0.1.0-alpha.5]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.4...v0.1.0-alpha.5
[0.1.0-alpha.4]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.3...v0.1.0-alpha.4
[0.1.0-alpha.3]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.2...v0.1.0-alpha.3
[0.1.0-alpha.2]: https://github.com/ThePrismSystem/savehalla/compare/v0.1.0-alpha.1...v0.1.0-alpha.2
[0.1.0-alpha.1]: https://github.com/ThePrismSystem/savehalla/releases/tag/v0.1.0-alpha.1
