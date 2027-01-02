# Supported emulators

Each supported emulator has a definition in
[android/core/src/main/resources/emulators](../android/core/src/main/resources/emulators). The
definition gives its packages, the folders of its saves and save states, and the source of each fact.
Emulators that share facts name a file in
[families](../android/core/src/main/resources/emulators/families), which has those facts.

These names stand for folders:

- `{android_data}` is the package's folder in `Android/data`.
- `{app_data}` is the package's private folder.
- `{shared}` is the shared storage of the device.

SaveHalla scans the game folders that you chose in SaveHalla, and also the game folders that the
emulator's settings name. It reads the games in an emulator's own folder through the helper, during
the sync of that emulator.

Some entries say that SaveHalla was not tested on a device with real saves of that emulator. If an
entry says nothing about this, do not think that it was tested. Make a backup of your saves before you
use two-way sync with an emulator for the first time.

If an emulator has a window on the second screen of the device, SaveHalla syncs after that window closes
too.

SaveHalla cannot read the game ID in `.pbp`, `.ecm`, `.mds`, `.isz` and `.gcz` files. It does not back
up the saves of a game that you have only in such a file, and the Status screen tells you. Convert a
PlayStation or PlayStation 2 game to `.chd`, a PSP game to `.iso` or `.cso`, and a GameCube or Wii game
to `.rvz`.

Some emulators can use the saves of one another. The list is in
[Use a save in another emulator](how-it-works.md#use-a-save-in-another-emulator).

## Dolphin

- Packages: `org.dolphinemu.dolphinemu`, `com.joeyos.dolphinemu`
- Systems: GameCube, Wii
- Save folder: `userDirectoryMode` in `{app_data}/shared_prefs/{package}_preferences.xml` selects it:
  - `3`: the folder that the key `customUserDirPath` names in the same file
  - `1`: `{shared}/dolphin-emu`
  - `2`: `dolphin-emu` on the SD card
  - all other values: `{android_data}/files`. DolphinCS also uses this folder while it has no access to all files. If that folder is empty, the old `{shared}/dolphin-emu`
- Game folders: `[General] ISOPath0`, `ISOPath1` and so on in `Config/Dolphin.ini`
- Moved saves: `[General] NANDRootPath` in `Config/Dolphin.ini` holds the Wii saves. `[Core] MemcardAPath` names the file of memory card A, and `GCIFolderAPath` names its GCI folder. Dolphin adds the game's region to each of these. `GCIFolderAPathOverride` names the GCI folder without a change.
- Per-game settings: `[Core] SlotA` and `MemoryCardSize` change the slot A card of a game, and `MemcardAPath` gives the game a card file of its own. They are in `GameSettings/<game ID>.ini`, `<first three>.ini` or `<first letter>.ini`. Dolphin first reads its own settings for games, in `{app_data}/files/Sys/GameSettings`. `[Main.General] NANDRootPath` gives a Wii game its own Wii folder.
- Not backed up: a memory card in slot B. If there is one, the Status screen tells you. The saves of Game Boy Advance games that you play in Dolphin (`GBA/Saves`) are not backed up either.
- Mods: on a memory card file, a game and a mod with the same four-letter ID have one save in SaveHalla. In a GCI folder, their saves stay separate. Update SaveHalla on all of your devices, because 0.1.0-beta.1 can still mix them
- Game IDs: SaveHalla reads the ID of a `.ciso` file itself, as sigil 2.3.0 cannot. It cannot read the ID of a `.gcz` file, so convert that file to `.rvz` in Dolphin. It accepts a GameCube ID only if the disc has the GameCube mark at 0x1C
- Save layout in sigil: `dolphin_standalone`
- Save states: `StateSaves`, files matching `^(?<id>[A-Z0-9]{4})[A-Z0-9]{2}\.s(?<slot>\d{2})$`. Dolphin and DolphinCS do not get each other's states.

## Eden

- Packages: `dev.eden.eden_emulator`, `dev.eden.eden_emulator.nightly`, `dev.eden.eden_nightly`, `dev.legacy.eden_emulator`, `dev.legacy.eden_emulator.nightly`, `com.miHoYo.Yuanshen.nightly`, `com.miHoYo.Yuanshen` (the optimized build, which has the package name of a game: SaveHalla uses it only if Android shows the name "Eden Optimized"), `dev.igawa6.edenduo`
- Systems: Switch. It does not play Switch 2 games, so SaveHalla ignores games whose ID starts with `0400`
- Save folder: `{android_data}/files`
- Game folders: `[UI] Paths\gamedirs\<n>\path` in `config/config.ini`
- Moved saves: `[UI] Paths\save_directory` in `config/config.ini` holds the saves in its `user/save` folder. If it is empty, saves stay in the NAND folder. `[UI] Paths\nand_directory` can move that folder. If that setting is empty, `[Data%20Storage] nand_directory` can move it. If a folder does not exist, the default stays in use. If the folder is on an SD card that is not in the device, the sync waits.
- Newer save folders: if `user/save/account/<user ID>/<title ID>/0` and `user/save/device/<title ID>/0` exist, SaveHalla uses them, the same as Eden
- Save layout in sigil: `eden`
- Game IDs: the `header_key` in `keys/prod.keys` in the save folder, for games with an encrypted header
- Save states: not backed up

## Citron Neo

- Packages: `org.citron.citron_emu`, `org.citron.citron_emu.ea`
- Moved saves: `[Data%20Storage] global_custom_save_path` in `config/config.ini` names the folder that you chose, with `/nand` at its end. The saves are in `user/save` in it. All other files, such as the users, stay in the `nand` folder of the app. Citron Neo does not use the save folder and NAND folder settings of Eden
- A save folder for one game: only Citron Neo on a computer can set it. SaveHalla does not read it
- Save layout in sigil: `citron`
- It does not open `.nsz` and `.xcz` files
- All other facts are the same as for Eden.

## Lemon

- Packages: `dev.lemon.lemon_emulator`, `dev.lemon.lemon_emulator.lite`, `dev.lemon.lemon_emulator.nightly`, `dev.lemon.lemon_emulator.experimental`, `dev.legacy.lemon_emulator`
- Packages with the name of a different app: `com.antutu.ABenchMark`, if Android shows the name "Lemon Spoofed", and `com.miHoYo.Yuanshen`, if Android shows the name "Lemon Optimized"
- Iron Lemon: `dev.ironlemon.ironlemon_emulator`, and `com.antutu.benchmark.full`, if Android shows the name "Iron Lemon Spoofed". It has the same folders as Lemon. It was not tested on a device with real saves
- Save layout in sigil: `lemon`
- All other facts are the same as for Eden.

## Azahar

- Packages: `org.azahar_emu.azahar`, `io.github.rfandango.azahar` (Azahar RF), `io.github.lime3ds.android`
- Systems: 3DS, also from `.bcci` and `.bcxi` files, which have a game and its update
- Save folder: the folder that the key `CITRA_DIRECTORY` names in `{app_data}/shared_prefs/{package}_preferences.xml`. Lime3DS builds from before Azahar use the key `LIME3DS_DIRECTORY`
- Game folders: `game_path` in `{app_data}/shared_prefs/{package}_preferences.xml`. Azahar RF can have
  more than one game folder, and keeps them in the JSON list `game_paths` in the same file
- Save layout in sigil: `azahar`
- Save states: `states`, files matching `^(?<id>[0-9A-F]{16})\.(?<slot>\d{2})\.cst$`
- Extra data: SaveHalla backs up the save of a game and its extra data (extdata). For a few games it backs up only the save, because their extra data has an ID that is not from the title ID, or is shared with other games.

## 3comp

- Packages: `io.github.exaltds`
- Systems: 3DS, from `.3ds`, `.cci`, `.cia`, `.zcci` and `.zcia` files
- Save folder: `{app_data}/files/savedata`. Each game has a folder there, with the name of its title ID. The save is in `user/savedata/<title ID>`, and the extra data is in `user/extdata`
- Game folders: 3comp copies a game into its own folder. Keep the file of the game in a folder that you chose in SaveHalla, so that SaveHalla can find the game in RomM
- Save layout in sigil: `azahar`. The files of a save are the same as in Azahar, so the two can use one save. As in Azahar, extra data with an ID that is not from the title ID of the game is not backed up
- ROM hacks: not backed up. 3comp keeps the saves of a hack apart from those of the original game
- Save states: not backed up

## Pocket Native

- Packages: `io.github.pocketnative`
- Systems: 3DS
- Folders: `PocketNative` on each storage volume, then `{android_data}/files` on each volume. Pocket Native builds each game that you add, and puts the build in `games/<title ID>`. SaveHalla uses the folder that has the build. If more than one has it, SaveHalla does not sync that game and tells you, because a setting of Pocket Native says which one it uses
- Save folder: `saves/<title ID>/user` in that folder. The save is in `savedata/<title ID>`, and the extra data is in `extdata`
- Save layout in sigil: `azahar`. The files of a save are the same as in Azahar
- SaveHalla backs up and restores a game only after you add it to Pocket Native
- Not synced: saves of Download Play. Versions before 0.7.0 kept saves in `games/<title ID>/data`. While a save is only there, SaveHalla leaves the game alone. The Status screen tells you to update Pocket Native and open it one time
- Save states: Pocket Native has none
- A backup was tested on an AYN Thor

## ctrnative

- Packages: `fr.portnatif.ctrnative`
- Systems: 3DS, from decrypted `.3ds` and `.cci` files
- Save folder: each game has a folder in `{android_data}/files` with a `rom.3ds` file. The name of the folder can be anything. The save is in `user/savedata/<title ID>`, and the extra data is in `user/extdata/game`. Super Mario 3D Land has no folder of its own, so its `user` folder is in `{android_data}/files`
- Save layout in sigil: `azahar`. The files of a save are the same as in Azahar. `<title ID>.secure` goes with the save, because some games use its values to refuse an older save
- SaveHalla backs up and restores a game only after you start it one time in ctrnative
- Save states: ctrnative has none
- A backup and a restore were tested on an AYN Thor, with a save that we made

## WiiDS

- Packages: `io.github.maddex712.wiids`
- Games that use the same save as Dolphin: Mario Kart Wii (Europe), New Super Mario Bros. Wii (USA) and Super Smash Bros. Brawl (USA)
- Games with saves that only WiiDS can use: Super Mario Galaxy (USA), Super Mario Sunshine (USA), Mario Kart: Double Dash!! (USA), Pokémon XD (USA), Pokémon Colosseum (USA) and Animal Crossing: City Folk (Europe)
- Save folder: each game has its own NAND folder: `{app_data}/files/WiiCompiled/NAND`, `{android_data}/files/nsmbw/NAND` and `{android_data}/files/brawl/NAND`. `nand_root` in the `Config.toml` file beside that folder can name a different one
- Save layout in sigil: `dolphin_standalone`. The files of a save are the same as in Dolphin
- Super Mario Galaxy: `title` in `nand`, `nand_slot1`, `nand_slot2`, `nand_slot3` and `nand_quick`, all in `{app_data}/files/galaxy`, and `{android_data}/files/galaxy/GalaxyData/saves`. SaveHalla always backs up and restores these folders together
- The other games: `{android_data}/files/sms/saves/card-a`, and `saves` in `mkdd`, `pokemon-xd`, `pokemon-colosseum` and `city-folk`, which are in `{android_data}/files`
- Save layouts of these games: `wiids-galaxy`, `wiids-sunshine`, `wiids-double-dash`, `wiids-pokemon-xd`, `wiids-pokemon-colosseum` and `wiids-city-folk`, which are SaveHalla's own
- SaveHalla backs up and restores a game only after you start it one time in WiiDS
- If you play New Super Mario Bros. Wii or Brawl from more than one set of files, such as a different dump or a mod, WiiDS has a save for each one in `Saves`. SaveHalla cannot tell which one is in use, so it leaves that game alone and tells you
- Not synced: Resident Evil 4 Wii Edition, and mods, such as Retro Rewind, MSMBWii, Eclipse, Kaizo Galaxy, Double Dash!! Plus, Pokémon XG and Project+. A mod has the game ID of the original game, but its save is different
- SaveHalla reads the full ID of the disc, for example `GMSE01`, for the games with saves that only WiiDS can use. Thus it does not give the save of Super Mario Sunshine to Eclipse, which has the ID `GMSE04`
- Not tested on a device with real saves

## PokeDaisy

These facts come from the source code of PokeDaisy 1.7.4-beta.1. Backups of Game Boy, Nintendo DS and 3DS saves
were tested on an AYN Thor with PokeDaisy 1.7.3. GameCube saves were not tested on a device.

- Packages: `com.pokedaisy.app`
- Systems: Game Boy, Game Boy Color, Game Boy Advance, Nintendo DS, 3DS, and GameCube from version 1.7.4
- Settings: `{app_data}/shared_prefs/pokedaisy.xml`
- Game folders: `roms_folders`, or `roms_folder` from older versions, and `roms` in the app folder, where PokeDaisy puts the games that you import. SaveHalla cannot read the ID of a 3DS or GameCube game there, so keep the file of that game also in a folder that you chose in SaveHalla
- App folder: `{android_data}/files`. If `{app_data}/files/storage-internal` is there, PokeDaisy could not make that folder, and it uses `{app_data}/files`
- Game Boy, Game Boy Advance and Nintendo DS saves: `<game file name>.sav`, else `<game file name>.srm`. SaveHalla looks for them in the same order as PokeDaisy:
  1. The folder that you set for that game (`romsavedir_<game file>`). If you set one, PokeDaisy looks only there.
  2. For a Nintendo DS game, the folder of the game
  3. The saves folder that you chose (`saves_dir_override`), else `saves` in the app folder
  4. The folders in `extra_save_dirs`
- If one of these folders is on an SD card that is not in the device, SaveHalla leaves the game alone until the card is back. It continues if it finds the save in an earlier folder.
- A new save goes to the saves folder that you chose. If you did not choose one, it goes to the first folder in this list.
- 3DS saves: as in Azahar, in `n3ds` in the app folder, or in the folder in `n3ds_dir_override`
- GameCube saves: as in Dolphin, in `{android_data}/files/wii/user`
- Save layouts in sigil: `mgba_standalone` (`mgba` for `.srm`), `melonds` (`libretro` for `.srm`), `azahar` and `dolphin_standalone`
- SaveHalla backs up and restores 3DS and GameCube games only after you start a game of that system one time in PokeDaisy
- 3DS games can also be `.bcci` and `.bcxi` files
- Not synced: games in `.zip` and `.7z` files, Wii games, which the released app does not have, and the fan games for computers
- Save states: not backed up

## Citra MMJ

- Packages: `org.citra.emu`
- Systems: 3DS
- Save folder: `{android_data}/files/citra-emu`, else `{shared}/citra-emu`, which the app uses on old versions of Android
- Save layout in sigil: `citra`
- Save states: Citra MMJ has none

## WatermelonDS

- Packages: `me.magnum.melondualds`, `me.magnum.melondualds.playstore`, `me.magnum.melondualds.nightly`
- Systems: Nintendo DS, from `.nds` files
- Settings: `{app_data}/shared_prefs/{package}_preferences.xml`
- Save folder: the folder of the game by default. If `use_rom_dir` is off, the folder that you chose in `sram_dir`. If `sram_dir` is not in use, there is one exception. A game that you open from a frontend, and that is not in the library's folders (`rom_search_dirs`), saves to `{android_data}/files/saves`.
- Save layout in sigil: `melonds`, or `libretro` when `save_file_use_srm_extension` names saves `.srm`
- Save states: `<game file name>.ml<slot>`. SaveHalla backs them up only if they are in the same folder as the saves. This is so when `save_state_location` is `save_dir`, the default. It is also so when `save_state_location` is `rom_dir` and the saves are in the folder of the game
- Not synced: the save of a Game Boy Advance game in the second slot

SaveHalla cannot read a save folder from a provider other than the device's own storage. The sync then
stops, and the Status screen shows the cause.

## melonDS

- Packages: `me.magnum.melonds`, `me.magnum.melonds.nightly`
- All other facts are the same as for WatermelonDS, but melonDS has no setting for `.srm` files. The two do not get each other's states.

## SeedlessDS

- Packages: `com.seedlessds.app`, `com.seedlessds.app.playstore`
- Systems: Nintendo DS, from `.nds` files
- Settings: `{app_data}/shared_prefs/seedless_config.xml`
- Save folder: `_SaveLocation` in the settings selects it:
  - `0`, the default: the folder of the game
  - `1`: `{app_data}/files/SeedlessDS/user/backup`
  - `2`: the folder that you chose in `_SaveFolder`, or the folder of `1` if there is none
- If you change the save location, a save stays in the app's storage until you start its game. SaveHalla uses that save until then
- Profiles: SaveHalla uses the profile that `_current` in `{app_data}/shared_prefs/profiles.xml` names. A profile other than Default has its own settings file and its own save folders
- Save layout in sigil: `desmume`, or `melonds` when `_RawSavFormat` names saves `.sav`. A game can have its own value
- Save states: `<game file name>_<slot>.dss`, in the same folder as the saves. In the app's storage, they are in `savestates`
- If RomM has a save that is shorter than the save chip of the game, SeedlessDS starts the game without a save

## DuckStation

- Packages: `com.github.stenzek.duckstation`
- Systems: PlayStation
- Save folder: `{android_data}/files`
- Settings: `shared_prefs/com.github.stenzek.duckstation_preferences.xml`. Each setting has the name `<section>/<key>`
- Game folders: `GameList/RecursivePaths` and `GameList/Paths` in the settings
- Moved saves: `MemoryCards/Directory` in the settings moves the cards, and `Folders/SaveStates` moves the states. A relative path starts at the save folder. `MemoryCards/Card1Path` and `Card2Path` name the shared cards. A relative path here starts at the card folder.
- Per-game settings: `[MemoryCards] Card1Type` and `Card2Type` in `gamesettings/<serial>.ini`. `Folders/GameSettings` can move that folder. A game's own `Card1Path` or `Card2Path` names the shared card that it uses.
- Save layout in sigil: `duckstation`
- Save states: `savestates`, files matching `^(?<id>[A-Z]{4}-\d{5})_(?<slot>\d+)\.sav$`. SaveHalla does not back up the resume state, `<serial>_resume.sav`.
- Memory cards have the name of the game, so SaveHalla finds a game's card by the IDs on the card
- If there is no card yet, a save from RomM goes to a new card. The card has the name of the ROM file without its disc number, its revision and the text in square brackets, if that name has a region such as `(USA)`. Most of DuckStation's titles have this form. SaveHalla does not restore to a name with other tags, such as `(Demo)`.
- Some games have more than one ID, for example a later release. DuckStation can use the first ID for the card and the states of all of them. SaveHalla does not find the states of such a game.
- If more than one card has saves of a game, SaveHalla uses the card with this name. If there is none, it uses the card that changed last.

## ARMSX1

- Packages: `com.nanodata.armsx`, version 0.7.0 or later. Version 0.1.4 kept its memory cards in a different folder, which SaveHalla does not read
- Systems: PlayStation
- Save folder: the data folder that you chose in ARMSX1's setup (`systemDir` in `shared_prefs/ARMSX2.xml`), else `{android_data}/files`
- Save layout in sigil: `armsx1`
- Save states: not backed up

## NetherSX2 and ARMSX2

- Packages: `xyz.aethersx2.android` (NetherSX2), `xyz.aethersx2.tturnip` (NetherSX2-Turnip), `com.armsx2`, `com.armsx2.nightly` (ARMSX2). SaveHalla shows and syncs them as separate emulators
- Systems: PlayStation 2
- Save folder: `{android_data}/files`. In ARMSX2, the `systemDir` folder in `shared_prefs/ARMSX2.xml` comes first
- Settings of ARMSX2: the memory card names are in the `config.global` preference of `shared_prefs/ARMSX2.xml`. The folders are in `PCSX2-Android.ini` in the save folder
- Settings of NetherSX2: `shared_prefs/<package>_preferences.xml`. Each setting has the name `<section>/<key>`
- Game folders: `GameList/RecursivePaths` and `GameList/Paths` in NetherSX2, and the `romsDirs` list in `shared_prefs/ARMSX2.xml` in ARMSX2
- Moved saves: `[Folders] MemoryCards` and `Savestates` in the settings. A relative path starts at the save folder
- Per-game settings: `[MemoryCards] Slot1_Filename` and `Slot2_Filename` in `gamesettings/<serial>_<CRC>.ini`. `[Folders] GameSettings` can move that folder. NetherSX2 names the file `<CRC>.ini`, and its `cache/gamelist.cache` gives the game for each CRC.
- Per-game cards: if ARMSX2's `memcard.perGame` preference is on, a game that has `mcd001.ps2` in slot 1 uses `<serial>.ps2`. If you chose a card for one game in ARMSX2, SaveHalla reads it from the `config.game.<serial>` preference. ARMSX2 copies this preference to the INI file at the next start of the game.
- Save layout in sigil: `pcsx2_standalone`
- Save states: `sstates`, files matching `^(?<id>[A-Z]{4}-\d{5}) \([0-9A-F]{8}\)\.(?<slot>\d{2})\.p2s$`. SaveHalla does not back up the resume state, `<serial> (<CRC>).resume.p2s`. NetherSX2 and ARMSX2 do not get each other's states.

## EmuCoreX

- Packages: `com.sbro.emucorex`
- Systems: PlayStation 2
- Save folder: the folder that `emulator_data_path` names in `{app_data}/files/datastore/settings.preferences_pb`, else `{android_data}/files`
- Game folders: `game_paths` and `game_path` in the same file
- Memory cards: `memory_card_slot_1` and `memory_card_slot_2` in the same file name the cards in `memcards`. If one slot is empty, SaveHalla uses only the card in the other slot. A game can have cards of its own, which `{android_data}/files/app-state/per-game-settings.json` names
- Save layout in sigil: `pcsx2_standalone`
- Save states: `sstates/<serial> (<CRC>).<slot>.p2s`. Other PlayStation 2 emulators do not get them
- Not tested on a device with real saves

## Play

- Packages: `com.virtualapplications.play`
- Systems: PlayStation 2
- Save folder: the memory cards are the folders `mc0` and `mc1` in `{app_data}/files/Play Data Files/vfs`. The save folders of a game start with its region and serial, such as `BASLUS-20152`
- Save layout: `play`, which SaveHalla packs itself
- Save states: `<name on the disc>.st<slot>.zip` in `states`, in `Play Data Files`
- Not tested on a device with real saves

## PPSSPP

- Packages: `org.ppsspp.ppsspp`, `org.ppsspp.ppssppgold`, `org.ppsspp.ppsspplegacy`, `org.ppsspp.ppssppduo` (PPSSPP Duo)
- Systems: PSP
- Save folder: the folder that `{app_data}/files/memstick_dir.txt` names, else the one of `{android_data}/files` and `{shared}` that holds a `PSP` folder. If the named folder itself has the name `PSP`, in capital or small letters, it is the PSP folder. Its saves are then in its `SAVEDATA`. For a folder from Android's file picker, this applies only if the folder is at the top of its volume. Thus PPSSPP makes a `PSP` folder in a folder such as `roms/psp`.
- Game folders: `[General] CurrentDirectory` in `PSP/SYSTEM/ppsspp.ini`, which is the last folder of the game browser
- Save layout in sigil: `ppsspp_standalone`
- Not backed up: a save with an ID that is not the ID of the game, which some later releases have
- Not backed up: game data that a game installs on the memory stick
- Save states: `PSP/PPSSPP_STATE`, files matching `^(?<id>[A-Z]{4}\d{5})_\d\.\d{2}_(?<slot>\d+)\.ppst$`

## Vita3K

- Packages: `org.vita3k.emulator`, `org.vita3kplus.emulator`
- Systems: PS Vita
- Save folder: `pref-path` in `{android_data}/files/config.yml`, else `{android_data}/files/vita`
- Installed games: each folder in `ux0/app` that holds `sce_sys/param.sfo`
- Profile: `user-id` in `config.yml` until you choose one in SaveHalla
- Save layout in sigil: `vita3k`
- Save states: not backed up

## Vita Native

- Packages: `dev.vitanative.library`
- Systems: PS Vita
- Save folder: `{app_data}/files/games/<title ID>/fs/savedata-<profile>`. SaveHalla uses the profile that is active in Vita Native
- Save layout: `vitanative`, which SaveHalla packs itself. Vita3K keeps its files in a different form, so the two cannot use the same save
- SaveHalla backs up and restores a game only after you start it one time in Vita Native
- Not synced: saves of games that you start with a patch. Vita Native keeps them in `patch-sessions`
- Save states: Vita Native has none
- Not tested on a device with real saves

## aPS3e

- Packages: `aenu.aps3e`, `aenu.aps3e.premium` (aPS3e Premium, which was not tested on a device)
- Systems: PS3
- Save folder: `{android_data}/files/aps3e/config`
- Installed games: each folder in `dev_hdd0/game` that holds `PS3_GAME/PARAM.SFO` or `PARAM.SFO`
- Save layout in sigil: `aps3e`
- Save states: not backed up

## RPCSX

- Packages: `net.rpcsx`
- Save folder: `{android_data}/files/config`
- Users: SaveHalla uses the user that `active_user` names in `{app_data}/shared_prefs/app_prefs.xml`
- Save layout in sigil: `rpcs3`
- All other facts are the same as for aPS3e.

## ARMSX3

- Packages: `com.armsx3`, `com.armsx3.play`
- Systems: PS3
- Save folder: the `config` folder in the folder that you chose in ARMSX3 (`systemDir` in
  `shared_prefs/ARMSX2.xml`), else `{android_data}/files/config`
- Installed games: the same as aPS3e
- Save layout in sigil: `armsx3`
- Save states: not backed up

## Cemu

- Packages: `info.cemu.cemu`
- Systems: Wii U
- Save folder: `{android_data}/files`, else `{app_data}/files`
- Game folders: `GamePaths/Entry` in `settings.xml`
- Moved saves: `mlc_path` in `settings.xml` names the folder that replaces `mlc01`
- Save layout in sigil: `cemu`
- Save states: not backed up

Sigil can read the game ID only from `.wua` files. For other Wii U files, SaveHalla can get the ID from
the name of the file, or from a RomM game with the same title and region.
[How SaveHalla works](how-it-works.md#which-game-a-file-is) explains this. If it finds no ID, it cannot
back up the saves of that game, and the Status screen tells you.

## Fractal

- Packages: `dev.dfd.fractal`
- Save folder: the folder that `path` names in `{app_data}/shared_prefs/data_folder.xml`, else as in Cemu. Fractal and SaveHalla use that folder only while Fractal has access to all files
- All other facts are the same as for Cemu.
- Not tested on a device with real saves

## hakuX

- Packages: `com.rfandango.haku_x`, `com.xboxmali.emulator.debug` (Xbox-Mali, which is made from hakuX)
- Systems: Xbox, from `.iso` and `.xiso` files
- Game folders: `gamesFolders` in `{app_data}/shared_prefs/x1box_prefs.xml`, or `gamesFolderUri` from older versions
- Save folder: `{app_data}/files/native/hdd/Partition1`, which is the E: drive as plain folders
- Save layout: `hakux`, which is SaveHalla's own layout
- Save states: not backed up. All the states of a game share copies of its cache drives in `files/native/states/<title id>.<version>/blobs`. A state does not load without these copies, so SaveHalla cannot restore a state file alone on a different device.

Sigil reads Xbox saves only from a drive image, so SaveHalla makes sigil's Xbox save itself. This save
is a zip of the game's `UDATA/<title id>/` and `TDATA/<title id>/` folders, with the time of each file.
A restore replaces both folders and sets the time of each file, because an Xbox game lists its saves by
these times. If there is a title update in `TDATA/<title id>/$u`, the save includes it.

## X1 BOX

These facts come from the source code of the app. SaveHalla was not tested with it on a device. The
restore was tested on empty drives of the same size, as a raw image and as a qcow2 image.

- Packages: `com.izzy2lost.x1box`
- Systems: Xbox, from `.iso` and `.xiso` files
- Game folders: `gamesFolderUri` in `{app_data}/shared_prefs/x1box_prefs.xml`
- Save folder: `{android_data}/files/x1box` or `{app_data}/files/x1box`, whichever has the drive image `hdd.img`. X1 BOX copies the image that you select to this file. If `hddPath` in `x1box_prefs.xml` names a different file that is there, SaveHalla uses the folder of that file. If there is no image, the saves are in `{app_data}/files/hakux/hdd/Partition1`, as plain folders.
- Save layout in sigil: `x1box`. The files are the same as those of hakuX. But each app signs the saves of some games with its own keys, so a game can say that a save from the other app is damaged. SaveHalla does not copy saves between them.
- Not synced: a drive image with a name other than `hdd.img`. SaveHalla tells you about it.
- Save states: not backed up
- Some games accept a save only on the console that made it. To use such a save on a different device, also copy `x1box/eeprom.bin` to that device. SaveHalla does not copy this file

The drive image has the saves of all games and a size of about 8 GB. SaveHalla reads and writes only the
saves of one game in it. The copy that SaveHalla keeps before a restore also has only that game. If the
game had no save before the restore, SaveHalla cannot remove the new one from the image. If such a
restore stops before it is complete, SaveHalla tells you to restore the save again. If X1 BOX starts
during a restore, SaveHalla stops. It puts the save back after you close X1 BOX.

SaveHalla does not restore a backup from a drive image to folders, or from folders to a drive image. It
tells you if a backup is of the other kind.

The hakuX core of X1 BOX uses a copy of the saves, and X1 BOX puts them back in the image after you
close the game. While X1 BOX still has to do this, SaveHalla does not sync. It asks you to open X1 BOX
and close it again.

## XenDroid

- Packages: `xendroid.compose`, `xendroid.compose.fork`
- Systems: Xbox 360
- Game folders: `game_dir_path` in `{app_data}/files/datastore/xendroid_prefs.preferences_pb`. XenDroid+ can have more than one, in `game_dir_paths`
- Save folder: `{android_data}/files/compose`
- Moved saves: `[Storage] content_root` in `xenia-canary.config.toml` moves the content folder. A relative path starts at the save folder. `content_root_secondary` names a second content folder, for example on an SD card. If the main content folder has no save folder for a game, SaveHalla uses the one in the second content folder.
- Save layout in sigil: `xendroid`
- Save states: not backed up

## X360 Mobile

These facts come from the app itself. A backup and a restore were tested on an AYN Thor, with a save that we made
for the test.

- Packages: `emu.x360mobile.com`
- Systems: Xbox 360
- Save folder: `{app_data}/files`
- Game folders: `game_folders` in `{app_data}/shared_prefs/android_library.xml`
- Moved saves: `[Storage] content_root` in `xenia-edge.config.toml` moves the content folder
- Save layout in sigil: `xenia_edge`
- Save states: not backed up

## Peanuts Native

- Packages: `dev.nxnative.android.peanuts`, `dev.nxnative.android.mali` (Valhall Native, which is made from Peanuts Native)
- Systems: Switch. It does not play Switch 2 games, so SaveHalla ignores games whose ID starts with `0400`
- Save folder: `{android_data}/files`, else `{app_data}/files`
- Moved saves, one game: `folder_save_<title id>` in `{app_data}/shared_prefs/launcher.xml` names the game's own save folder. The folder holds the save directly, and `<folder>_device` next to it holds the device save. If this folder is the global save folder, the game uses the global folder
- Moved saves, all games: `save_dir` in `{app_data}/shared_prefs/peanuts.xml` names the global save folder, which holds a `<title id>` folder for each game. If the global folder has no save for a game and the app's own folder has one, Peanuts Native uses the save in the app's folder. There is one exception. If `saves-folder/<title id>` shows that the game already used the global folder, Peanuts Native uses the global folder
- Not backed up: saves of users other than the first. If there are any, the Status screen tells you.
- Game IDs: the `header_key` in `{app_data}/files/keys/prod.keys`, for games with an encrypted header
- Save layout in sigil: `peanuts`
- Save states: not backed up

## Asterwake

- Packages: `dev.asterwake.android`
- Systems: Switch 2 and Switch, from `.nup`, `.nsp`, `.xci`, `.nsz` and `.xcz` files
- Save folder: `{android_data}/files`, else `{app_data}/files`
- Moved saves: a game's own save folder, the same as in Peanuts Native. This version has no global save folder.
- Not backed up: saves of users other than the first, the same as in Peanuts Native
- Game IDs: the `header_key` in `{app_data}/no_backup/prod.keys`, for games with an encrypted header
- Save layout in sigil: `peanuts`
- Save states: not backed up

## Banana Native

- Packages: `dev.bananative.app`, `dev.bananative.android`
- Systems: Switch 2 and Switch, from `.nup` and `.nsp` files. SaveHalla does not read `.nx` files
- Save folder and a game's own save folder: the same as in Asterwake, because the two share their code
- Moved saves, all games: `folder_saves_root` in `{app_data}/shared_prefs/launcher.xml` names the save folder, which holds a `<title id>` folder for each game. The game's own save folder comes first. If the save folder for all games is not there, the sync stops and the Status screen tells you
- Save layout in sigil: `peanuts`
- Save states: not backed up

## Alpine

- Packages: `dev.nxnative.android.thormesh`
- Systems: Switch 2 and Switch
- Moved saves, all games: the setting has the name `folder_save_root`
- All other facts are the same as for Banana Native, because Alpine is made from it.

## Flycast

- Packages: `com.flycast.emulator`
- Systems: Dreamcast, from `.gdi`, `.cdi`, `.chd` and `.cue` files
- Save folder: `data` in the folder that `home_directory` names in `{app_data}/shared_prefs/{package}_preferences.xml`. By default, that is `{android_data}/files`
- Settings: `emu.cfg` in the same folder that holds `data`
- Moved saves: `Dreamcast.VMUPath` names a folder for memory cards, and `Dreamcast.SavestatePath` names one or more folders for states. Flycast reads a file from there if it is there, and from `data` if it is not. SaveHalla does the same. A card or state that is new on this device goes to `data`
- Memory cards: if `PerGameVmu` is on, each game has its own card in the first slot, `<game ID>_vmu_save_A1.bin`. If it is off, all games share `vmu_save_A1.bin`. SaveHalla reads a missing value as on, which is the default from Flycast 2.7. In Flycast 2.6 and older, the default is off, so update Flycast. A game can have its own value, `config.PerGameVmu` in the section with the ID of the game
- Save layout in sigil: `flycast_standalone`
- Save states: `<game file name>.state` and `<game file name>_<slot>.state`
- Not synced: arcade games
- Not tested on a device with real saves

## Gopher64

- Packages: `io.github.gopher64.gopher64`
- Systems: Nintendo 64, from `.z64`, `.n64` and `.v64` files, also in a zip or 7z
- Save folder: `{android_data}/files/data/saves`
- Names: `<name>-<SHA-256>.eep`, `.sra`, `.fla` and `.mpk`. The name is from the header of the game, and the SHA-256 is that of the full game. Thus, the first sync reads each Nintendo 64 game in full, one time
- Save layout in sigil: `mupen64plus_standalone`. Sigil knows the files by a different name and has the bytes of `.sra` and `.fla` files in a different order, so SaveHalla converts the two
- Save states: `{android_data}/files/data/states`, `<name>-<SHA-256>.state<slot>`
- Not synced in full: Dezaemon 3D. Its save has 96 KB. Sigil keeps only the first 32 KB, and a restore cuts the file to that size. If you play this game, turn off Gopher64 in SaveHalla
- Not synced: saves of homebrew on a virtual SD card (`.img`) or in the game itself (`.romsave`)

## Joey64

- Packages: `com.joeysretro.joey64`
- Systems: Nintendo 64, from `.z64`, `.n64` and `.v64` files, also in a zip or 7z
- Save folder: `saves` in the data folder that `tree` names in `{app_data}/shared_prefs/data_folder.xml`, else `{app_data}/files/saves`
- With a data folder, Joey64 plays a copy in `{app_data}/files/saves` and puts it back later. If that copy has changes that are not in the data folder, SaveHalla leaves the game alone, and the Status screen tells you to open and close the game in Joey64
- Save format: a data folder can have its saves as RetroArch or RMG names and stores them. SaveHalla reads only the RetroArch format. If you use the other one, the Status screen tells you to change it
- Save layout in sigil: `mupen64plus_next`
- Save states: `<game file name>.state<slot>` in `states`, beside `saves`. SaveHalla does not back up the states that Joey64 makes when you close a game (`.auto`)
- Not synced: the disks of the 64DD (`.disk_save`) and the Game Boy saves that you use with the Transfer Pak

## Lemuroid

- Packages: `com.swordfish.lemuroid`
- Systems: Game Boy, Game Boy Color, Game Boy Advance, Nintendo 64, Nintendo DS, Mega Drive, Master System, Game Gear, Sega CD, PlayStation
- Save folder: `{android_data}/files/saves`, files named `<game file name>.srm`. For Nintendo DS, see the next item
- Nintendo DS: if melonDS is the core, the newer of `.srm` and `.dsv` is the save. Lemuroid uses a `.sav` file only if there is no other. If DeSmuME is the core, `.dsv` is the save. The core is `pref_key_core_selection_nds` in `{app_data}/files/harmony_prefs/harmony_options`. If it is not set, the core is DeSmuME when there is a `.dsv` file, else melonDS
- Save layout in sigil: the layout of the core that Lemuroid has for the system, as in RetroArch
- Save states: `{android_data}/files/states/<core>`, `<game file>.slot1` to `.slot4`. SaveHalla does not back up the state that Lemuroid makes when you close a game, because Lemuroid can load it in place of a newer save. It also does not back up Nintendo DS states, which need a second file
- Not synced: games in a zip, and games of all other systems, such as NES, SNES, PSP, PlayStation 2, GameCube and 3DS

## PICO-8

- Packages: `io.wip.pico8`
- Systems: PICO-8, from `.p8` and `.p8.png` files
- Save folder: `{shared}/Documents/pico8/data/cdata`
- The code of a cart gives the name of its save, with `cartdata("name")`. SaveHalla reads the cart to get that name. Carts with the same name have the same save. A cart that does not call `cartdata` has no save. SaveHalla finds the name only if it is written in full in the cart itself. It does not find a name that the code makes from parts, or a name in an `#include` file
- Game folders: to sync the carts that you get in Splore, add `Documents/pico8/data` to the game folders in SaveHalla
- Save layout: `pico8`, which SaveHalla packs itself
- Save states: PICO-8 has none
- Not tested on a device with real saves

## ScummVM

- Packages: `org.scummvm.scummvm`
- Save folder: `{app_data}/files/saves`, or the folder that `savepath` in `scummvm.ini` names
- SaveHalla finds your games in `{app_data}/files/scummvm.ini`, where ScummVM keeps its list. To match a game with RomM, give its folder the name that the game has in RomM, or select the game on the Status screen
- A save is `<game ID>.<slot>`. The game ID is the name of the game's section in `scummvm.ini`. It can be different on each device
- Save layout: `scummvm`, which SaveHalla packs itself
- Not synced: a game with a save folder of its own, more than one game in the same folder (only the first one syncs), and the saves of engines that do not put the game ID in the file name
- Save states: ScummVM has none
- Not tested on a device with real saves

## RetroArch

- Packages: `com.retroarch.aarch64`, `com.retroarch`, `com.retroarch.ra32`, `com.retroarch.quest`
- Systems: Game Boy, Game Boy Color, Game Boy Advance, Nintendo 64, Nintendo DS, Mega Drive, 32X, Master System, Game Gear, Sega CD, PlayStation, PSP, Saturn, Dreamcast
- Settings: `retroarch.cfg` in `{android_data}/files`, else `{app_data}/files`
- Save layout in sigil: the library name of the game's core without `_libretro`, such as `mgba`
- Save states: `<game file name>.state` and `.state1` and up, in the state folder

RetroArch gives a game's saves and states the name of the game's file. By default, it puts them in a
folder with the name of the core. SaveHalla finds the core of each game in RetroArch's history and
playlists, and the name of the core's folder in the core's `.info` file. If a game in a playlist has no
core, the core of the playlist applies. The `.info` files of Mupen64Plus-Next give a different name from
the core itself, so SaveHalla uses the name from the core.

If RetroArch's history and playlists do not contain a game, SaveHalla looks for a save with the name of
the game. It uses the core whose folder contains the newest of those saves. If RetroArch does not
sort saves by core, or the save is only in RomM, SaveHalla looks in RetroArch's play time logs, which have a folder for each core.
RetroArch writes a log when you close the game in its menu. If there is no log, SaveHalla uses the only
installed core that plays the system. SaveHalla gets the installed cores from the folder in
`libretro_directory`, and their systems from the `.info` files.

If two or more installed cores play the system and nothing above names one, SaveHalla asks you which one
you use. It uses your answer until RetroArch's history, playlists or play time logs name a core. To change
an answer, select "Change core" on the game. In Back up only, it asks
about a save that is only in RomM when you want to restore it.

SaveHalla does not ask in these cases, and the Status screen tells you what to do:

- RetroArch sorts saves by core, and the save is not in the folder of an installed core. RetroArch does
  not read such a save. Move it to the folder of your core, or download the core that made it.
- Two games have files with the same name, for example a Game Boy and a Game Boy Advance game that you
  play in mGBA. RetroArch can keep one save file for both, so SaveHalla leaves both games alone. Give one
  of the files a different name, then play that game. If RetroArch keeps the save states of two games in
  the same files, SaveHalla leaves those states alone too.
- The game is in a zip file and has no save. Play the game once.

The Status screen also tells you if SaveHalla cannot read the history or the `.info` file. The setting
`content_history_path` names the history file.

RetroArch keeps folders from Android's file picker as `saf://` links. SaveHalla reads each link as the
folder to which it points.

If RetroArch cannot open the folder in `savefile_directory` or `savestate_directory`, it ignores the
setting. It uses the folder of an earlier settings file, or else `saves` or `states` in its default
folder. This occurs, for example, when Android forgot the permission. SaveHalla then uses the same
folder as RetroArch and tells you on the Status screen. If the folder is on an SD card that is out,
SaveHalla does not sync what is on it until the card is in again, and tells you on the Status
screen. RetroArch does not do this check for `system_directory`.

A save or state in the other folder can be old. Two-way sync asks you which one to keep. Back up only
does not send one that is older than the last one it sent.

Override files can move the save and state folders of a game. They are in `<config folder>/<core>/`.
RetroArch reads them in this order, and a later file replaces the settings of an earlier file:

1. `<core>.cfg`
2. `<content folder>.cfg`
3. `<game>.cfg`

`rgui_config_directory` names the config folder. The default is `config` next to `retroarch.cfg`. If
`auto_overrides_enable` is off, SaveHalla does not read the override files, the same as RetroArch.

Core options can change where a core saves. For example, a core can use one memory card for each game, or
one card for all games. SaveHalla reads the options from the file that RetroArch uses. This is
`<game>.opt`, `<content folder>.opt` or `<core>.opt` in `<config folder>/<core>/`, else
`retroarch-core-options.cfg`. Flycast keeps its memory cards in `dc` in the system folder, unless
`reicast_per_content_vmus` gives each game its own cards.

A shared memory card of these systems does not always say which game a save is from:

- Dreamcast, with the default options of Flycast
- Sega CD, with the default options of Genesis Plus GX
- Saturn, if you turn on the shared memory of Beetle Saturn, or use Yaba Sanshiro

SaveHalla knows the saves of some games by name. For each other save on the card, it asks you "Which game
is this save from?" and shows your games for the system, the last played game first. It then backs up the
save with that game and remembers your answer. To correct a wrong answer, select "Wrong game?" on the game
that has the save. A save that you gave no game stays in the list, and has "Wrong game?" too.

You can also choose one memory card for each game in the core's options. SaveHalla then has no questions.
The game starts with an empty card, so first copy its save to the new card in the console's memory screen,
if the core has one.

SaveHalla scans a cartridge game in a `.zip` or `.7z` if the archive holds one game. The saves have the
name of the file that RetroArch opened, which is the file in the archive or the archive itself.
SaveHalla does not scan these archives:

- archives that hold discs
- `.7z` archives that have a password
- `.7z` archives that need more than 72 MB of memory to unpack

SaveHalla does not back up RetroArch's automatic states (`.state.auto`). If "Auto Load State" is on,
RetroArch loads such a state at the start of a game, and the state hides a newer save. Thus, when SaveHalla
puts another save in place, it moves the automatic state of that game to the backup of the earlier save. The
Status screen then tells you. The state can have progress that is not in a save. To get the state back, restore
that backup from Older saves. SaveHalla deletes the backup, with the state, after 30 days.

SaveHalla reads "Auto Load State" from RetroArch's settings and override files. If it is off, SaveHalla leaves
the automatic states alone. If the settings do not contain it, SaveHalla moves the state. If two games use the
same names for their states, SaveHalla also leaves the states alone. Then turn off "Auto Load State" in RetroArch.

RetroArch's own cloud sync can send saves to the RetroArch sync path of the same RomM server. In this
case, SaveHalla does not sync RetroArch. Sigil 2.3.0 finds the saves of SNES, NES, PC Engine, Neo Geo
Pocket, WonderSwan and Lynx, but cannot sync them. Thus this page does not list those systems.
