# Supported emulators

Each supported emulator has a definition in
[android/core/src/main/resources/emulators](../android/core/src/main/resources/emulators). The
definition gives its packages, the folders of its saves and save states, and the source of each fact.

These names stand for folders:

- `{android_data}` is the package's folder in `Android/data`.
- `{app_data}` is the package's private folder.
- `{shared}` is the shared storage of the device.

SaveHalla scans the game folders that you chose in SaveHalla, and also the game folders that the
emulator's settings name. It reads the games in an emulator's own folder through the helper, during
the sync of that emulator.

Some emulators can use the saves of one another. The list is in
[Use a save in another emulator](how-it-works.md#use-a-save-in-another-emulator).

## Dolphin

- Packages: `org.dolphinemu.dolphinemu`, `com.joeyos.dolphinemu`
- Systems: GameCube, Wii
- Save folder: `userDirectoryMode` in `{app_data}/shared_prefs/{package}_preferences.xml` selects it:
  - `3`: the folder that the key `customUserDirPath` names in the same file
  - `1`: `{shared}/dolphin-emu`
  - `2`: `dolphin-emu` on the SD card
  - all other values: `{android_data}/files`. If that folder is empty, the old `{shared}/dolphin-emu`
- Game folders: `[General] ISOPath0`, `ISOPath1` and so on in `Config/Dolphin.ini`
- Moved saves: `[General] NANDRootPath` in `Config/Dolphin.ini` holds the Wii saves. `[Core] MemcardAPath` names the file of memory card A, and `GCIFolderAPath` names its GCI folder. Dolphin adds the game's region to each of these. `GCIFolderAPathOverride` names the GCI folder without a change.
- Per-game settings: `[Core] SlotA` and `MemoryCardSize` change the slot A card of a game, and `MemcardAPath` gives the game a card file of its own. They are in `GameSettings/<game ID>.ini`, `<first three>.ini` or `<first letter>.ini`. Dolphin first reads its own settings for games, in `{app_data}/files/Sys/GameSettings`. `[Main.General] NANDRootPath` gives a Wii game its own Wii folder.
- Not backed up: a memory card in slot B. If there is one, the Status screen tells you.
- Game IDs: SaveHalla reads the ID of a `.ciso` file itself, as sigil 2.0.0 cannot. It accepts a GameCube ID only if the disc has the GameCube mark at 0x1C
- Save layout in sigil: `dolphin_standalone`
- Save states: `StateSaves`, files matching `^(?<id>[A-Z0-9]{4})[A-Z0-9]{2}\.s(?<slot>\d{2})$`. Dolphin and DolphinCS do not get each other's states.

Sources:

- Source/Core/Core/ConfigLoaders/GameConfigLoader.cpp MapINIToRealLocation: [Core] and [Main.Core] in a game's settings are the main settings' [Core], so MemcardAPath there gives the game a memory card file of its own
- Source/Android/app/src/main/java/org/dolphinemu/dolphinemu/utils/DirectoryInitialization.kt: the user folder is getExternalFilesDir(null)
- Source/Core/Core/Config/MainSettings.cpp: [Core] SlotA and MemoryCardSize in Dolphin.ini
- Source/Core/Core/State.cpp: states are StateSaves/\<game ID>.s\<slot, two digits>
- Source/Core/Core/State.cpp: a state whose version differs from STATE_VERSION doesn't load
- argosy-sigil docs/platforms/gamecube.md and wii.md: dolphin_standalone save paths
- Source/Core/DiscIO/Blob.cpp CreateBlobReader: a CISO file is opened by its magic, whichever console the disc in it is for
- Source/Core/DiscIO/CISOBlob.h: a .ciso file has a header of 0x8000 bytes with the block size and a map of the blocks, then the blocks that are there
- Source/Core/DiscIO/DiscUtils.h: a Wii disc has 0x5D1C9EA3 at 0x18, and a GameCube disc has 0xC2339F3D at 0x1C
- com.joeyos.dolphinemu (DolphinCS) preferences on a device: customUserDirPath is the user folder picked in the app, in use while userDirectoryMode is 3 (0 is the default folder)
- Source/Core/Core/Config/MainSettings.cpp: [General] NANDRootPath and [Core] MemcardAPath, GCIFolderAPath and GCIFolderAPathOverride in Dolphin.ini
- Source/Core/UICommon/UICommon.cpp InitCustomPaths: NANDRootPath replaces the Wii folder
- Source/Android/app/src/main/java/org/dolphinemu/dolphinemu/features/settings/ui/SettingsFragmentPresenter.kt: the Wii NAND Root is a folder picker, stored as a path
- Source/Core/Core/Config/MainSettings.cpp GetMemcardPath and GetGCIFolderPath: a custom card file gets .\<region> before its extension and a custom GCI folder /\<region> (JPN for Japan), replacing any region already there
- Source/Core/Core/HW/EXI/EXI_DeviceMemoryCard.cpp GetGCIFolderPath: GCIFolderAPathOverride is used as it is
- Source/Core/Core/ConfigLoaders/GameConfigLoader.cpp GetGameIniFilenames: per-game settings are \<first letter>.ini, \<first three>.ini, \<ID>.ini and \<ID>r\<revision>.ini in GameSettings, loaded in that order
- Source/Android/app/src/main/java/org/dolphinemu/dolphinemu/utils/DirectoryInitialization.kt: the old \<shared>/dolphin-emu folder is used while getExternalFilesDir(null) is empty
- DolphinCS (JoeysRetroHandhelds/DolphinCS) DirectoryInitialization.kt getUserDirectoryPath: userDirectoryMode 1 is \<shared>/dolphin-emu and 2 is dolphin-emu on the first removable volume
- Source/Android/app/src/main/java/org/dolphinemu/dolphinemu/utils/DirectoryInitialization.kt: the settings Dolphin ships for games are in filesDir/Sys/GameSettings, and Source/Core/Core/ConfigLoaders/GameConfigLoader.cpp loads them before the player's
- Source/Core/Core/Config/MainSettings.cpp: game folders are [General] ISOPath\<n> in Dolphin.ini, ISOPaths of them
- Data/Sys/GameSettings: GDQ, GWT, GWL, GST, GDX, GDK, GQ4 and GPXJ01 set [Core] MemoryCardSize; Source/Core/Core/Config/MainSettings.cpp defaults it to -1 and GetMemcardPath adds .\<blocks> to a smaller card's name
- Source/Core/Core/ConfigLoaders/GameConfigLoader.cpp MapINIToRealLocation: a game's [Main.General] is the main settings' [General], so NANDRootPath there gives the game a Wii folder of its own
- Source/Core/Core/Config/MainSettings.cpp: [Core] SlotB is a second memory card, GC/MemoryCardB.\<region>.raw or GC/\<region>/Card B

## Eden

- Packages: `dev.eden.eden_emulator`, `dev.eden.eden_emulator.nightly`, `dev.legacy.eden_emulator`, `com.miHoYo.Yuanshen` (the optimized build, which uses the ID of a game), `dev.igawa6.edenduo`
- Systems: Switch. It does not play Switch 2 games, so SaveHalla ignores games whose ID starts with `0400`
- Save folder: `{android_data}/files`
- Game folders: `[UI] Paths\gamedirs\<n>\path` in `config/config.ini`
- Moved saves: `[UI] Paths\save_directory` in `config/config.ini` holds the saves in its `user/save` folder. If it is empty, saves stay in the NAND folder. `[UI] Paths\nand_directory` can move that folder. If that setting is empty, `[Data%20Storage] nand_directory` can move it. If a folder does not exist, the default stays in use. If the folder is on an SD card that is not in the device, the sync waits.
- Newer save folders: if `user/save/account/<user ID>/<title ID>/0` and `user/save/device/<title ID>/0` exist, SaveHalla uses them, the same as Eden
- Save layout in sigil: `eden`
- Game IDs: the `header_key` in `keys/prod.keys` in the save folder, for games with an encrypted header
- Save states: not backed up

Sources:

- src/android/app/src/main/java/org/yuzu/yuzu_emu/utils/DirectoryInitialization.kt: the user folder is getExternalFilesDir(null)
- argosy-sigil docs/platforms/switch.md: eden saves under nand/user/save, one folder per profile and title
- src/android/app/src/main/jni/android_config.cpp: ReadUIValues reads Paths\nand_directory and Paths\save_directory under [UI] after Config::ReadDataStorageValues, a NAND folder only when set, and an empty save folder means the NAND folder
- src/android/app/src/main/jni/android_config.cpp: game folders are the gamedirs array under [UI] Paths in config/config.ini
- src/frontend_common/config.cpp: ReadDataStorageValues reads nand_directory under [Data%20Storage]; a path holding characters such as ! or = is written in quotes, which are dropped on reading
- src/core/hle/service/filesystem/filesystem.cpp: save data is rooted at the save folder, so saves are under \<save folder>/user/save
- src/android/app/src/main/java/org/yuzu/yuzu_emu/utils/PathUtil.kt: a picked folder is stored as a path, such as /storage/\<volume>/\<folder>
- src/android/app/build.gradle.kts: nightly builds end in .nightly, and the optimized flavor is com.miHoYo.Yuanshen
- src/common/fs/path_util.cpp SetEdenPath: a folder that isn't there leaves the default in use
- src/core/file_sys/savedata_factory.cpp GetFutureSaveDataPath: user/save/account/\<user ID>/\<title ID>/0 and user/save/device/\<title ID>/0 are used when they exist
- src/core/loader/loader.cpp: Switch 2 games are not supported
- src/common/fs/path_util.cpp and src/core/crypto/key_manager.cpp: prod.keys is in the user folder's keys folder, and header_key in it reads the header of a game's NCA files
- src/core/file_sys/submission_package.cpp: an NSP is a list of files, and those that end in .tik are tickets
- NSP files on a device: the name of a ticket starts with the title ID
- src/core/file_sys/card_image.cpp: an XCI has a HFS0 list of partitions, and the game is in the one named secure
- src/core/file_sys/common_funcs.h: the title IDs of a game's DLC start at the game's ID plus 0x1000
- src/core/crypto/aes_util.cpp: an NCA header is encrypted with AES-XTS in sectors of 0x200 bytes, with the sector number in big-endian order

## Azahar

- Packages: `org.azahar_emu.azahar`, `io.github.rfandango.azahar` (Azahar RF), `io.github.lime3ds.android`
- Systems: 3DS
- Save folder: the folder that the key `CITRA_DIRECTORY` names in `{app_data}/shared_prefs/{package}_preferences.xml`. Lime3DS builds from before Azahar use the key `LIME3DS_DIRECTORY`
- Game folders: `game_path` in `{app_data}/shared_prefs/{package}_preferences.xml`. Azahar RF can have
  more than one game folder, and keeps them in the JSON list `game_paths` in the same file
- Save layout in sigil: `azahar`
- Save states: `states`, files matching `^(?<id>[0-9A-F]{16})\.(?<slot>\d{2})\.cst$`
- Extra data: SaveHalla backs up the save of a game and its extra data (extdata). For a few games it backs up only the save, because their extra data has an ID that is not from the title ID, or is shared with other games.

Sources:

- argosy-sigil 2.0.0 docs/platforms/3ds.md: the extdata folder is the title ID shifted right 8 bits; a title with another ID or shared extdata syncs its data folder only
- src/android/app/src/main/java/org/citra/citra_emu/utils/PermissionsHandler.kt: the user folder is CITRA_DIRECTORY in the default shared preferences, a document tree link
- src/android/app/src/main/java/org/citra/citra_emu/utils/GameHelper.kt: the game folder is game_path in the default preferences
- rfandango/azahar-rf GameFolders.kt: Azahar RF keeps every game folder as game_paths, a JSON list in the default preferences, and the first one as game_path too
- src/core/savestate.cpp: states are \<title ID, 16 hex digits>.\<slot, two digits>.cst
- src/common/common_paths.h: STATES_DIR is states
- argosy-sigil docs/platforms/3ds.md: azahar save paths under sdmc
- src/android/app/src/main/java/org/citra/citra_emu/utils/CitraDirectoryUtils.kt: Lime3DS kept the user folder as LIME3DS_DIRECTORY, which Azahar takes over on an upgrade

## WatermelonDS

- Packages: `me.magnum.melondualds`, `me.magnum.melondualds.playstore`, `me.magnum.melondualds.nightly`
- Systems: Nintendo DS, from `.nds` files
- Settings: `{app_data}/shared_prefs/me.magnum.melondualds_preferences.xml`
- Save folder: the folder of the game by default. If `use_rom_dir` is off, the folder that you chose in `sram_dir`. If `sram_dir` is not in use, there is one exception. A game that you open from a frontend, and that is not in the library's folders (`rom_search_dirs`), saves to `{android_data}/files/saves`.
- Save layout in sigil: `melonds`, or `libretro` when `save_file_use_srm_extension` names saves `.srm`
- Save states: `<game file name>.ml<slot>`. SaveHalla backs them up only if they are in the same folder as the saves. This is so when `save_state_location` is `save_dir`, the default. It is also so when `save_state_location` is `rom_dir` and the saves are in the folder of the game

SaveHalla cannot read a save folder from a provider other than the device's own storage. The sync then
stops, and the Status screen shows the cause.

Sources:

- WatermelonDS (a melonDS Android fork) impl/SharedPreferencesSettingsRepository.kt: use_rom_dir (default true) puts saves beside the game; otherwise sram_dir, a string set holding a tree URI, is the save folder
- impl/emulator/SramProvider.kt: the save is the game's file name with its extension replaced by sav, or srm when save_file_use_srm_extension is on
- impl/SharedPreferencesSettingsRepository.kt getSaveStateDirectory: save_state_location save_dir (the default) keeps states with the saves, rom_dir beside the game, internal_dir in the app's files
- impl/FileSystemSaveStatesRepository.kt: states are \<game file name without extension>.ml\<slot>
- argosy-sigil 2.0.0 docs/platforms/nds.md: layout melonds is {stem}.sav; the default (libretro) row is {stem}.srm
- app/build.gradle.kts: the Play Store and nightly builds end in .playstore and .nightly
- impl/SharedPreferencesSettingsRepository.kt getSaveFileDirectory and impl/FileSystemRomsRepository.kt getRomAtUri: a game opened from a frontend that isn't in the library (the rom_search_dirs folders) has no known folder, so its saves go to getExternalFilesDir/saves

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
- If more than one card has saves of a game, SaveHalla uses the card with this name. If there is none, it uses the card that changed last.

Sources:

- src/core/system.cpp: states are \<serial>_\<slot>.sav, and \<serial>_resume.sav for the resume state
- src/core/settings.cpp: the [MemoryCards] section and its card types
- argosy-sigil docs/platforms/psx.md: duckstation cards memcards/\<title>_1.mcd by default
- android_settings_interface.cpp: on Android the settings are shared preferences named \<section>/\<key>, such as MemoryCards/Card1Type; build 0.1-8969 on a device has no settings.ini
- DuckStation 0.1-8969 on a device: game folders are the string set GameList/RecursivePaths
- src/core/settings.cpp EmuFolders::LoadConfig and LoadPathFromSettings: the card folder is [MemoryCards] Directory, the state folder [Folders] SaveStates and the game settings folder [Folders] GameSettings, a relative path being below the data folder
- src/core/settings.cpp GetSharedMemoryCardPath: a shared card is [MemoryCards] Card\<n>Path, below the card folder when relative, else shared_card_\<n>.mcd
- src/core/system.cpp GetMemoryCardPathForSlot and data/resources/gamedb.yaml saveName: a card by title takes the database's save name, which has the region and no revision
- src/core/system.cpp GetGameSettingsPath and GetGameMemoryCardPath: a game's settings are \<serial>.ini in the game settings folder, and its [MemoryCards] Card\<n>Type and Card\<n>Path win over the global ones
- src/core/system.cpp GetMemoryCardPathForSlot, src/core/game_database.cpp GetSaveTitle and data/resources/gamedb.yaml and discsets.yaml: a card is named after its game's saveName, or its disc set's, which has the region, such as Final Fantasy VII (USA)

## ARMSX1

- Packages: `com.nanodata.armsx`
- Systems: PlayStation
- Save folder: the data folder that you chose in ARMSX1's setup (`systemDir` in `shared_prefs/ARMSX2.xml`), else `{android_data}/files`
- Save layout in sigil: `armsx1`
- Save states: not backed up

Sources:

- argosy-sigil docs/platforms/psx.md: psxlab/cards/card1.mcd and card2.mcd under the data root, the folder picked in ARMSX1's setup, else Android/data/com.nanodata.armsx/files
- ARMSX1 android/app/build.gradle: the app is com.nanodata.armsx
- ARMSX1 android/app/src/main/java/com/armsx2/runtime/MainActivityRuntime.kt and ui/onboarding/OnboardingViewModel.kt: setup stores the picked data folder as the systemDir preference in shared_prefs/ARMSX2.xml, an absolute path; internal storage removes it, and an unset or unwritable one means getExternalFilesDir(null)

## NetherSX2 and ARMSX2

- Packages: `xyz.aethersx2.android` (NetherSX2), `com.armsx2`, `com.armsx2.nightly` (ARMSX2). SaveHalla shows and syncs them as separate emulators
- Systems: PlayStation 2
- Save folder: the `systemDir` folder in ARMSX2's settings (`shared_prefs/ARMSX2.xml`), else `{android_data}/files`
- Settings of ARMSX2: the memory card names are in the `config.global` preference of `shared_prefs/ARMSX2.xml`. The folders are in `PCSX2-Android.ini` in the save folder
- Settings of NetherSX2: `shared_prefs/xyz.aethersx2.android_preferences.xml`. Each setting has the name `<section>/<key>`
- Game folders: `GameList/RecursivePaths` and `GameList/Paths` in NetherSX2, and the `romsDirs` list in `shared_prefs/ARMSX2.xml` in ARMSX2
- Moved saves: `[Folders] MemoryCards` and `Savestates` in the settings. A relative path starts at the save folder
- Per-game settings: `[MemoryCards] Slot1_Filename` and `Slot2_Filename` in `gamesettings/<serial>_<CRC>.ini`. `[Folders] GameSettings` can move that folder. NetherSX2 names the file `<CRC>.ini`, and its `cache/gamelist.cache` gives the game for each CRC.
- Per-game cards: if ARMSX2's `memcard.perGame` preference is on, a game that has `mcd001.ps2` in slot 1 uses `<serial>.ps2`. If you chose a card for one game in ARMSX2, SaveHalla reads it from the `config.game.<serial>` preference. ARMSX2 copies this preference to the INI file at the next start of the game.
- Save layout in sigil: `pcsx2_standalone`
- Save states: `sstates`, files matching `^(?<id>[A-Z]{4}-\d{5}) \([0-9A-F]{8}\)\.(?<slot>\d{2})\.p2s$`. SaveHalla does not back up the resume state, `<serial> (<CRC>).resume.p2s`. NetherSX2 and ARMSX2 do not get each other's states.

Sources:

- pcsx2/VMManager.cpp: states are \<serial> (\<CRC>).\<slot, two digits>.p2s in sstates
- pcsx2/SaveState.h and SaveState.cpp: each state holds g_SaveVersion, and one of another version doesn't load
- NetherSX2 v2.2n-4248, MemoryCardNamePreference.smali: its user folder is getExternalFilesDir(null) and its settings are shared preferences named \<section>/\<key>, such as MemoryCards/Slot1_Filename; it has no inis/PCSX2.ini
- NetherSX2 v2.2n-4248: game folders are the string sets GameList/RecursivePaths and GameList/Paths in its preferences, as in DuckStation
- NetherSX2 v2.2n-4248, NativeLibrary.smali: a game's own settings are gamesettings/\<CRC>.ini
- NetherSX2 v2.2n-4248, cache/gamelist.cache: GLCE, a version, then for each game its path, serial and title as length and text, type, region, size, date, CRC and compatibility, all little-endian
- argosy-sigil docs/platforms/ps2.md: pcsx2_standalone cards under memcards
- ARMSX2 platforms/android MainActivityRuntime.kt: the systemDir preference in shared_prefs/ARMSX2.xml is the data folder, an absolute path or, in older versions, a document tree link; unset means getExternalFilesDir(null)
- ARMSX2 platforms/android/app/src/main/cpp/native-lib.cpp: PCSX2's settings are \<data folder>/PCSX2-Android.ini, the base settings layer, and a game's own are gamesettings/\<serial>_\<CRC>.ini, read as the game layer
- ARMSX2 pcsx2/Pcsx2Config.cpp EmuFolders::LoadConfig: [Folders] MemoryCards, Savestates and GameSettings (defaults memcards, sstates and gamesettings), a relative path being below the data folder
- ARMSX2 platforms/android MainActivityRuntime.kt: game folders are the romsDirs preference in shared_prefs/ARMSX2.xml, a JSON list; older versions kept one folder under roms
- ARMSX2 platforms/android ConfigStore.kt and Settings.kt toJson: the settings are a JSON object in the config.global preference of shared_prefs/ARMSX2.xml, with memoryCardSlot1Filename and memoryCardSlot2Filename
- ARMSX2 platforms/android Settings.kt applyTo and native-lib.cpp setSetting and commitSettings: each game's resolved settings go into the base layer, which is saved, so PCSX2-Android.ini names the card of the game run last
- ARMSX2 platforms/android Settings.kt hasOwnCard and withOwnCard: with the memcard.perGame preference on, a game whose slot 1 is still mcd001.ps2 plays \<serial>.ps2
- ARMSX2 platforms/android ConfigStore.kt keyForGame: a game's own settings are a JSON object with only what differs, in the config.game.\<serial> preference of shared_prefs/ARMSX2.xml

## PPSSPP

- Packages: `org.ppsspp.ppsspp`, `org.ppsspp.ppssppgold`
- Systems: PSP
- Save folder: the folder that `{app_data}/files/memstick_dir.txt` names, else the one of `{android_data}/files` and `{shared}` that holds a `PSP` folder. If the named folder itself has the name `PSP`, in capital or small letters, it is the PSP folder. Its saves are then in its `SAVEDATA`. For a folder from Android's file picker, this applies only if the folder is at the top of its volume. Thus PPSSPP makes a `PSP` folder in a folder such as `roms/psp`.
- Game folders: `[General] CurrentDirectory` in `PSP/SYSTEM/ppsspp.ini`, which is the last folder of the game browser
- Save layout in sigil: `ppsspp_standalone`
- Save states: `PSP/PPSSPP_STATE`, files matching `^(?<id>[A-Z]{4}\d{5})_\d\.\d{2}_(?<slot>\d+)\.ppst$`

Sources:

- UI/NativeApp.cpp: the memory stick folder is named in memstick_dir.txt in the internal data folder
- Core/SaveState.cpp: states are \<game ID>_\<version>_\<slot>.ppst in PSP/PPSSPP_STATE
- argosy-sigil docs/platforms/psp.md: ppsspp_standalone saves under PSP/SAVEDATA
- Core/System.cpp GetSysDirectory: a memory stick folder that is itself named PSP, in any case, is the PSP folder
- Common/File/Path.cpp GetFilename and Common/File/AndroidContentURI.cpp GetLastPart: the name of a folder from Android's picker is its whole path below the volume
- PSP/SYSTEM/ppsspp.ini: the folder of the game browser is [General] CurrentDirectory
- UI/NativeApp.cpp: without memstick_dir.txt, Android 10 and older use shared storage

## PPSSPP Duo

- Packages: `org.ppsspp.ppssppduo`
- All other facts are the same as for PPSSPP, because the two share their code. The memory stick folder in `memstick_dir.txt` can be a document tree link. SaveHalla reads the link as the folder that it names

Sources:

- android/build.gradle.kts: the duo flavor is org.ppsspp.ppssppduo
- UI/NativeApp.cpp: memstick_dir.txt names the memory stick folder, as in PPSSPP

## Vita3K

- Packages: `org.vita3k.emulator`, `org.vita3kplus.emulator`
- Systems: PS Vita
- Save folder: `pref-path` in `{android_data}/files/config.yml`, else `{android_data}/files/vita`
- Installed games: each folder in `ux0/app` that holds `sce_sys/param.sfo`
- Profile: `user-id` in `config.yml` until you choose one in SaveHalla
- Save layout in sigil: `vita3k`
- Save states: not backed up

Sources:

- vita3k/app/src/app_init.cpp (Android): config.yml sits in the external files folder and the Vita tree in its vita/ folder
- vita3k/config/include/config/config.h: pref-path moves the Vita tree; user-id is the profile Vita3K plays as
- vita3k/packages/src/pkg.cpp: installed apps are ux0/app/\<TITLE_ID>, with sce_sys/param.sfo
- argosy-sigil 2.0.0 docs/platforms/psvita.md: layout vita3k, saves at ux0/user/{profile}/savedata/{save_id}/, default user 00

## aPS3e

- Packages: `aenu.aps3e`
- Systems: PS3
- Save folder: `{android_data}/files/aps3e/config`
- Installed games: each folder in `dev_hdd0/game` that holds `PS3_GAME/PARAM.SFO` or `PARAM.SFO`
- Save layout in sigil: `aps3e`
- Save states: not backed up

Sources:

- aPS3e Application.java: the app's data is getExternalFilesDir("aps3e"), with RPCS3's tree in config/
- argosy-sigil 2.0.0 docs/platforms/ps3.md: layout aps3e, saves at dev_hdd0/home/00000001/savedata/

## ARMSX3

- Packages: `com.armsx3`, `com.armsx3.play`
- Systems: PS3
- Save folder: the `config` folder in the folder that you chose in ARMSX3 (`systemDir` in
  `shared_prefs/ARMSX2.xml`), else `{android_data}/files/config`
- Installed games: the same as aPS3e
- Save layout in sigil: `armsx3`
- Save states: not backed up

Sources:

- argosy-sigil 2.0.0 docs/platforms/ps3.md: layout armsx3, rooted at files/config/ or the folder the player picked, user 00000001
- ARMSX3 on a device: shared_prefs/ARMSX2.xml systemDir names the folder the player picked, and its config/ holds dev_hdd0 and config.yml

## Cemu

- Packages: `info.cemu.cemu`
- Systems: Wii U
- Save folder: `{android_data}/files`, else `{app_data}/files`
- Game folders: `GamePaths/Entry` in `settings.xml`
- Save layout in sigil: `cemu`
- Save states: not backed up

Sigil can read the game ID only from `.wua` files. For other Wii U files, SaveHalla can get the ID from
the name of the file, or from a RomM game with the same title and region.
[How SaveHalla works](how-it-works.md#which-game-a-file-is) explains this. If it finds no ID, it cannot
back up the saves of that game, and the Status screen tells you.

Sources:

- src/android/app/src/main/java/info/cemu/cemu/common/android/context/ContextExtensions.kt: the user folder is getExternalFilesDir(null), else filesDir
- src/android/app/src/main/java/info/cemu/cemu/CemuApplication.kt: settings and mlc01 sit in that user folder
- src/config/CemuConfig.cpp: game folders are GamePaths/Entry in settings.xml
- argosy-sigil 2.0.0 docs/platforms/wiiu.md: layout cemu, saves at mlc01/usr/save/\<high>/\<low>/user/\<profile>/

## hakuX

- Packages: `com.rfandango.haku_x`
- Systems: Xbox, from `.iso` and `.xiso` files
- Save folder: `{app_data}/files/native/hdd/Partition1`, which is the E: drive as plain folders
- Save layout: `hakux`, which is SaveHalla's own layout
- Save states: not backed up. All the states of a game share copies of its cache drives in `files/native/states/<title id>.<version>/blobs`. A state does not load without these copies, so SaveHalla cannot restore a state file alone on a different device.

Sigil reads Xbox saves only from a drive image, so SaveHalla makes sigil's Xbox save itself. This save
is a zip of the game's `UDATA/<title id>/` and `TDATA/<title id>/` folders, with the time of each file.
A restore replaces both folders and sets the time of each file, because an Xbox game lists its saves by
these times. If there is a title update in `TDATA/<title id>/$u`, the save includes it.

Sources:

- hakuX android/app/src/main/java/com/rfandango/haku_x/data/hdd/HddStore.kt and XboxHdd.kt: the core keeps the Xbox drive as folders in files/native/hdd, one Partition\<n> folder per partition; E: is Partition1, with saves in UDATA/\<title id>/ and a title's data in TDATA/\<title id>/, names matched without case
- data/GameScanner.kt: games are .iso, .xiso, .cso and .cci files; SaveHalla reads the .iso and .xiso ones
- argosy-sigil 2.0.0 docs/platforms/xbox.md: the save is a zip of UDATA/\<save id>/ and TDATA/\<save id>/ with each file's time; sigil reads them only from a disk image
- RomM 5.5.2 backend/handler/filesystem/assets_handler.py hash_zip_contents and zip_identity_hash: how RomM hashes the zip
- hakuX android/app/src/main/java/com/rfandango/haku_x/data/SaveStateStore.kt and native/state/cache.c: states are files/native/states/\<title id>.\<version>/slot\<n>.hxs, and a state lists its cache drive files as copies in blobs/ beside them; loading fails when a copy is missing

## XenDroid

- Packages: `xendroid.compose`, `xendroid.compose.fork`
- Systems: Xbox 360
- Save folder: `{android_data}/files/compose`
- Moved saves: `[Storage] content_root` in `xenia-canary.config.toml` moves the content folder. A relative path starts at the save folder. `content_root_secondary` names a second content folder, for example on an SD card. If the main content folder has no save folder for a game, SaveHalla uses the one in the second content folder.
- Save layout in sigil: `xendroid`
- Save states: not backed up

Sources:

- emulator-core/src/main/java/xendroid/compose/Application.java: the storage root is getExternalFilesDir("compose")
- argosy-sigil 2.0.0 docs/platforms/xbox360.md: layout xendroid, saves under content/\<XUID>/\<title id>/00000001/
- emulator-core/src/main/java/xendroid/compose/Application.java get_global_config_file: settings are xenia-canary.config.toml in the storage root, written by toml++
- xenia/kernel/xam/content_manager.cc and content_manager.h SelectContentRoot: [Storage] content_root_secondary is a second content root; a \<XUID>/\<title id>/\<content type> folder is read from it while the content root has none
- xenia/app/xenia_main.cc: [Storage] content_root moves the content folder, below the storage root when relative; XenDroid's storage root is getExternalFilesDir("compose") (Utils.get_storage_root_path)
- xenia/kernel/title_id_utils.h and xenia/emulator.cc: content/\<XUID>/FFFE07D1/00010000/\<XUID> holds the profile of a player, with a file for each game played, and no save

## Peanuts Native

- Packages: `dev.nxnative.android.peanuts`
- Systems: Switch. It does not play Switch 2 games, so SaveHalla ignores games whose ID starts with `0400`
- Save folder: `{android_data}/files`, else `{app_data}/files`
- Moved saves, one game: `folder_save_<title id>` in `{app_data}/shared_prefs/launcher.xml` names the game's own save folder. The folder holds the save directly, and `<folder>_device` next to it holds the device save. If this folder is the global save folder, the game uses the global folder
- Moved saves, all games: `save_dir` in `{app_data}/shared_prefs/peanuts.xml` names the global save folder, which holds a `<title id>` folder for each game. If the global folder has no save for a game and the app's own folder has one, Peanuts Native uses the save in the app's folder. There is one exception. If `saves-folder/<title id>` shows that the game already used the global folder, Peanuts Native uses the global folder
- Not backed up: saves of users other than the first. If there are any, the Status screen tells you.
- Game IDs: the `header_key` in `{app_data}/files/keys/prod.keys`, for games with an encrypted header
- Save layout in sigil: `peanuts`
- Save states: not backed up

Sources:

- argosy-sigil 2.0.0 docs/platforms/switch.md: layout peanuts, saves at saves/\<title id>/ and saves/\<title id>_device/ in the app's files folder
- Peanuts Native on a device: saves are in Android/data/\<package>/files/saves/\<title id>/, with a \<title id>.work copy and an empty \<title id>.lock file beside each, which are not saves; the private files folder holds none
- Peanuts Native on a device: the global save folder is save_dir in shared_prefs/peanuts.xml and holds a \<title id> folder per game
- Asterwake's Folders.java and GameActivity.saveDir (the same code): a game's picked save folder is folder_save_\<title id> in shared_prefs/launcher.xml, used as the save itself
- Users.java and UserSaveDirs.java: another user's save is \<save folder>_user_\<user ID>, and the first user's is the save folder itself
- Peanuts Native app/SavesFolder.java pick and AppStorage.save: with a global save folder set, a game still plays the app's own save while that one holds a save, the global folder holds none, and saves-folder/\<title id> doesn't say it lives there
- Peanuts Native on a device: it does not play Switch 2 games, whose IDs start with 0400
- Peanuts Native on a device: prod.keys is in the private files folder's keys folder

## Asterwake

- Packages: `dev.asterwake.android`
- Systems: Switch 2 and Switch, from `.nup` and `.nsp` files
- Save folder: `{android_data}/files`, else `{app_data}/files`
- Moved saves: a game's own save folder, the same as in Peanuts Native. This version has no global save folder.
- Not backed up: saves of users other than the first, the same as in Peanuts Native
- Save layout in sigil: `peanuts`
- Save states: not backed up

Sources:

- android/app/src/main/java/dev/nxnative/android/AppStorage.java: a game's save is saves/\<title id> in getExternalFilesDir, with saves/\<title id>_device beside it
- Folders.java and GameActivity.saveDir: a picked save folder is folder_save_\<title id> in shared_prefs/launcher.xml
- docs/guides/getting-started.md: games are dump folders, .nup files or .nsp files; SaveHalla reads the files
- Users.java and UserSaveDirs.java: another user's save is \<save folder>_user_\<user ID>, and the first user's is the save folder itself

## Banana Native

- Packages: `dev.bananative.android`
- Systems: Switch 2, from `.nup` and `.nsp` files
- Save folder and moved saves: the same as in Asterwake, because the two share their code
- Save layout in sigil: `peanuts`
- Save states: not backed up

Sources:

- android/app/build.gradle: the release app is dev.bananative.android
- AppStorage.java, Folders.java and GameActivity.saveDir: the same save folders as Asterwake
- Users.java and UserSaveDirs.java: another user's save is \<save folder>_user_\<user ID>, and the first user's is the save folder itself

## RetroArch

- Packages: `com.retroarch.aarch64`, `com.retroarch`, `com.retroarch.ra32`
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
- A game with the same file name could own the save, for example a Game Boy and a Game Boy Advance game
  that you play in mGBA. Play the game once.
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

SaveHalla does not back up RetroArch's automatic states (`.state.auto`).

RetroArch's own cloud sync can send saves to the RetroArch sync path of the same RomM server. In this
case, SaveHalla does not sync RetroArch. Sigil 2.0.0 finds the saves of SNES, NES, PC Engine, Neo Geo
Pocket, WonderSwan and Lynx, but cannot sync them. Thus this page does not list those systems.

Sources:

- argosy-sigil 2.0.0 docs/sync.md "Unclaimed saves": a client passes the names that the player gave a game in claimed, and a later claim for another game moves the save
- configuration.c config_load_file: savefile_directory and savestate_directory count only if path_is_directory accepts them, and system_directory has no such check
- pkg/android/phoenix-common/src/com/retroarch/browser/preferences/util/UserPreferences.java: retroarch.cfg sits in getExternalFilesDir(null) when it exists there, else in filesDir
- frontend/drivers/platform_unix.c (Android): saves and states default to saves/ and states/ beside it; history and core info sit in the app's data folder
- runloop.c: a save goes in savefile_directory (the content's folder when empty or savefiles_in_content_dir), then the content's folder name (sort_savefiles_by_content_enable), then the core's library_name (sort_savefiles_enable, on by default); states likewise
- configuration.c: cloud_sync_enable, cloud_sync_driver and webdav_url say if and where RetroArch syncs
- argosy-sigil 2.0.0: SNES, NES, PC Engine, Neo Geo Pocket, WonderSwan and Lynx are located but not synced
- tasks/task_cloudsync.c: cloud_sync_sync_saves syncs the saves and states folders together
- libretro-common/vfs/vfs_implementation_saf.c: a saf:// path is the document tree link with % and / escaped, then / and the path under the tree
- configuration.c: content_history_path holds the history file; newer versions move it to playlists/builtin/. Without it, content_history_directory names the folder
- argosy-sigil 2.0.0 docs/sync.md "Unclaimed saves": a Saturn, Sega CD or Dreamcast save on a shared volume names no game, so sigil lists it as unowned unless a table or an earlier sync gives its owner
- argosy-sigil 2.0.0 docs/platforms/README.md: a libretro core's layout is its library name without _libretro; one without a row of its own takes {stem}.srm
- configuration.c config_load_override: override files are \<config folder>/\<core name>/\<core name>.cfg, \<content folder name>.cfg and \<game name>.cfg, appended in that order
- file_path_special.c APPLICATION_SPECIAL_DIRECTORY_CONFIG: the config folder is rgui_config_directory, else the folder retroarch.cfg is in; frontend/drivers/platform_unix.c sets Android's default to config
- mupen64plus-libretro-nx libretro/libretro.c retro_get_system_info: library_name is Mupen64Plus-Next, though the .info files of the gles2 and gles3 builds have a corename of their own; runloop.c sorts saves by library_name
- runloop.c RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY and configuration.c system_directory: the system folder, or the content's own when that is empty or systemfiles_in_content_dir is on
- flycast core/oslib/oslib.cpp getVmuPath and shell/libretro/libretro.cpp: VMUs are \<system folder>/dc/vmu_save_\<port>.bin unless reicast_per_content_vmus is VMU A1 or All VMUs
- runloop.c runloop_init_core_options_path: core options come from one file, \<game>.opt, \<content folder>.opt or \<core>.opt in \<config folder>/\<core>/, else core_options_path or retroarch-core-options.cfg beside retroarch.cfg
- argosy-sigil 2.0.0 docs/platforms/psx.md, saturn.md, segacd.md and dreamcast.md: the core options that change which files a core saves to
- runloop.c runloop_path_set_basename: a game in an archive names its saves after the file in it, in the archive's folder
- playlist.c: an entry with no core of its own (DETECT) plays with the playlist's default_core_path
- configuration.c auto_overrides_enable: off, no override file is loaded
- frontend/drivers/platform_unix.c (Android): with shared storage writable, the default folders are in \<shared>/RetroArch
- configuration.c libretro_directory: the folder of the installed cores
- core_info.c: the .info file of a core names it in corename, and the systems it plays in database
- runtime_file.c runtime_log_init: with content_runtime_log, on by default, closing a game writes \<runtime_log_directory, else playlists/logs>/\<corename>/\<game>.lrtl
