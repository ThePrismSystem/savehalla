# More emulators: design

Beans: `savehalla-b3sj`, `savehalla-w5jm`, `savehalla-g28h`, `savehalla-j76s`. Milestone: `savehalla-ps7n` (0.1.0-alpha.14).

The facts about each emulator come from its source, read on 2027-01-01. Where the source is closed or the fact is not confirmed, this document says so.

## Why

The user keeps a list of emulators from Recompa and the Obtainium Emulation Pack, which players of the AYN Thor use. alpha.14 must support these apps as well as it supports the emulators it has now. There are no users of the app to protect yet, so the better structure wins over the smaller change.

The user also wants as little duplicate code as possible, and one standard way to do each thing.

## Goals

- Support the 27 apps in the bean, and the nightly versions of the emulators that SaveHalla has.
- For each app, follow every setting that moves saves: a data folder that the player selects, a save folder for one game, settings for one game, profiles, and the card or file format.
- Add a fork with one small file and no Kotlin code.
- Use sigil's formats where sigil can read the save, so that a save can go to another emulator.
- Fix the three small bugs.

"Support" means: backup, two-way sync, older saves, and save states where the app has them as files. "Use in another emulator" works where the formats are the same.

## Limits

- SaveHalla does not download definitions. The root helper trusts their paths, so they stay in the signed app.
- SaveHalla does not guess that an unknown app is a fork.
- SaveHalla does not support each separate game port (apps with one game), such as those that Peanuts Native builds.
- Save states never go from one emulator to another.
- No part of an emulator's code goes into SaveHalla. Most of them are GPL.

## What must not happen

- SaveHalla writes a save to a folder that the emulator does not use.
- SaveHalla takes the saves of one app for those of another.
- SaveHalla deletes or hides a save because a setting changed or an SD card is out.

Some apps use a default folder when they cannot use the one that the player selected. SaveHalla follows the same rule as the app, with one exception: if the selected folder is on a storage card that is out, the sync stops with a message. An old save in the default folder must not look like the newest one. If SaveHalla cannot tell which folder the app uses, the sync also stops.

## Approaches

How to describe related emulators:

1. **Base files for each family (selected).** A base holds what all apps of an engine share. Each app has its own file with its packages, names, folders and sources.
2. **A fork points to another emulator** ("same as Eden"). This is a smaller change, but facts that are true only for Eden would reach its forks.
3. **A full file for each app.** This needs no code, but makes about 12 near copies.

The user asked for 1 if it is the better solution. It is, and no users means no risk in the change.

How to read apps that sigil does not know:

1. **Show sigil a tree that it knows (selected).** SaveHalla already does this for moved folders (`Redirects`). The definition says which real folder is where in the tree.
2. **A packer in Kotlin for each app.** This makes more code, and the saves could not go to other emulators.

Only apps with no matching sigil format get a packer, and they share one.

## The shared parts

These replace the old fields and classes. They are not added next to them. A part comes in the pull request that first needs it.

### 1. Families

`emulators/families/<engine>.json` holds a part of a definition, and a definition names it with `"family": "yuzu"`. The loader puts the two together before it reads them as an `EmulatorDefinition`. A field in the app's file replaces the same field of the base, and `sources` are added together. There are no other rules, and a base cannot have a base. The result is checked as a full definition.

Apps with the same facts are one definition with more than one package. A base is only for apps that share facts and also have different ones:

| Base | Definitions |
|---|---|
| `yuzu` | Eden (with Eden Duo), Citron Neo, Lemon |
| `nxnative` | Peanuts Native, Banana Native, Asterwake, Alpine, Valhall Native |
| `citra` | Azahar (with Azahar RF), Citra MMJ |
| `azahar-native` | 3comp, Pocket Native, ctrnative |
| `cemu` | Cemu, Fractal |
| `pcsx2` | NetherSX2 (with Turnip), ARMSX2, EmuCoreX |
| `rpcs3` | aPS3e, ARMSX3, RPCSX |

These become one definition: WatermelonDS and melonDS, hakuX and Xbox-Mali, PPSSPP and PPSSPP Duo. The file that now holds NetherSX2 and ARMSX2 becomes two, because their settings are different.

`catalog.json` keeps only apps that SaveHalla can name but does not support. The others get their names from the definitions.

### 2. One way to read a setting

`Setting` replaces the three lists of file formats and their parsers in `SaveRootSource`, `GameFolderSource` and `OptionSource`. It only reads: a file, a format, a section, a key or key pattern, and a condition. It returns one value or a list. What a path means (a subfolder, a fixed folder) belongs to the save root or the place.

If an INI file has a key two times, one of today's parsers takes the first value and another takes the last. Dolphin, Eden and PCSX2 all take the last, so `Setting` does too.

EmuCoreX needs one more format, `datastore` (Android's Preferences DataStore). The parser reads only the types that EmuCoreX uses, and refuses the rest.

### 3. One way to write a path

`PathTemplate` gets the parts that depend on the game: `{title_id}`, `{save_id}`, `{high}`, `{low}`, `{serial}`, `{stem}` and `{profile}`. It works in both directions: from a game to its path, and from a path to its game. A path that fits more than one game gives none.

SaveHalla fills in the paths of the games that it knows, and looks for others only below the fixed part of the path. So it does not scan large folders, and a new save has a place too.

### 4. Places

A place says where a part of sigil's tree really is:

```json
{ "at": "sdmc/.../title/{high}/{low}/data/00000001", "is": "{root}/{title_id}/user/savedata/{title_id}" }
```

In place of `is`, a place can take its path from a `Setting`. It can have a second path for reading an older save. Places replace `MovedFolder`, `SecondaryRoot`, `PerGameFolders` and the global save folder, and they give the same `Redirects` as now.

These stay in Kotlin, because they have real logic and no second user: Dolphin's memory cards and regions, Eden's newer folders (the user ID is reversed), the choice between two folders in Peanuts, and RetroArch's planner.

### 5. Saves named after the game's file

`MelonSaves` becomes `fileSaves`: the folder (beside the game, from a setting, or of the app), a subfolder for the profile, and the sigil layout. The layout gives the ending: `melonds` is `.sav`, `desmume` is `.dsv`, and the default is `.srm`. WatermelonDS, melonDS, SeedlessDS, Joey64 and Lemuroid use it.

### 6. One packer for saves that sigil does not know

`XboxSaveUnit`, its collector and its restorer become `FolderUnit`. It makes a zip from the files of one game, which a path template selects, and hashes it as RomM does. It also follows redirects, which the Xbox code does not do now. hakuX keeps the unit that it has now, byte for byte, and a test holds that before the change. Play!, PICO-8, ScummVM and some WiiDS games use it too.

### 7. States

`StateRule` gets one more way to name a game: the full file name with its ending (Lemuroid).

Today all apps with one layout share their states unless `stateMakers` says otherwise. This turns around: an app's states are its own, unless the definition names apps that can load them. PPSSPP and its Gold version are such a pair.

### 8. Apps with the package name of another app

Some builds use the package name of a different app, to get a faster mode of the phone. `com.miHoYo.Yuanshen` is Eden Optimized, Lemon Optimized, or the real game. `com.antutu.ABenchMark` is Lemon Spoofed or the real benchmark.

A definition gives the label that it expects for such a package. SaveHalla compares it each time it needs the definitions, because the player can install an app while SaveHalla runs, and leaves out a definition that does not match. If no label matches, SaveHalla does not touch the app. Two definitions can have the same package only if both give a label.

### 9. Sources in one place

The sources stay in the definitions only. `docs/emulators.md` keeps what a player needs and links to them, and the rule in `CLAUDE.md` changes.

## Saves in RomM

**Back up only:** each app always has its own slot on each device, with the package in its name. Today this is so only for apps with one layout, so Eden and Lemon would share a slot and push out each other's versions.

**Two-way sync:** RomM has one current save for each game and format, as now. Apps with the same format continue each other's progress, on one device or on two. If both sides changed, SaveHalla asks the player, as now, and it keeps a safety copy before each write. So 3comp and Azahar share a save when both are turned on.

Apps share a format only if a test copied a save in both directions. If the bytes are different, the app gets its own tag in RomM and shares with no other app. For this, the tag becomes separate from the sigil layout.

ScummVM and PICO-8: confirm the platform names against a RomM 5.5.2 server before their definitions are written.

## The apps

`data` is `{android_data}/files`, and `private` is `{app_data}/files`.

### Relatives of emulators that SaveHalla has

| App | Packages | What is different |
|---|---|---|
| Citron Neo | `org.citron.citron_emu`, and `.ea` | It ignores Eden's NAND and save folder settings on Android. The player's save folder is `global_custom_save_path` with `global_custom_save_path_enabled` in `config.ini`. `[CustomSavePaths]` gives one game its own folder, but the Android app has no screen that sets it, so SaveHalla does not read it. Newer save folders as in Eden. Sigil layout `citron`. |
| Lemon | `dev.lemon.lemon_emulator`, `.lite`, `.nightly`, `.experimental`, `dev.legacy.lemon_emulator`, `com.antutu.ABenchMark`, `com.miHoYo.Yuanshen` | Same settings as Eden. Two package names need the label. Sigil layout `lemon`. |
| Citra MMJ | `org.citra.emu` | The user folder is `data/citra-emu`. On Android 10 and older it can be `citra-emu` in shared storage. No setting moves it. No save states in the source. |
| Fractal | `dev.dfd.fractal` | The data folder is `path` in `data_folder.xml`, when the app has access to all files and the folder is there. Else `data`, or `private`. `mlc_path` in `settings.xml` moves the saves, and Cemu's own definition must read it too. |
| melonDS | `me.magnum.melonds`, and `.nightly` | Same definition as WatermelonDS. It does not have the `.srm` setting, and a missing setting already means off. |
| NetherSX2-Turnip | `xyz.aethersx2.tturnip` | As NetherSX2, whose source is closed. Its APK confirms the package name, which its preferences file has too. |
| EmuCoreX | `com.sbro.emucorex` | `emulator_data_path`, `memory_card_slot_1` and `_2` in the DataStore file `settings`. Cards for one game are in its settings for each game (`memoryCardSlot1`, `dedicatedMemoryCards`). A card can be a folder. States: `<serial> (<CRC>).<slot>.p2s`. |
| RPCSX | `net.rpcsx` | `data/config`. It has more than one user. SaveHalla uses the active one. |
| Xbox-Mali | `com.xboxmali.emulator.debug` | Same definition as hakuX, after a check on a device. Its APK contains hakuX's storage code. The package name ends in `.debug` in all its releases. |
| X360 Mobile | `emu.x360mobile.com` | Closed source, made from Xenia Edge. The APK names `xenia-edge.config.toml`, `content_root` and `storage_root`. Confirm the folders on a device. Sigil layout `xenia_edge`. |
| Alpine | `dev.nxnative.android.thormesh` | Made from Banana Native. Switch 2 games. |
| Valhall Native | the package of its release APK | `dev.nxnative.android.mali`. Made from Peanuts Native, without its global save folder. It runs only on Mali graphics chips. |

### Apps with a save format that sigil knows

| App | Packages | Where the saves are |
|---|---|---|
| Flycast | `com.flycast.emulator` | `home_directory` in the preferences. `Dreamcast.VMUPath` in `emu.cfg` moves the memory cards, but Flycast still reads an older card in the default folder until it writes a new one. `PerGameVmu`: if it is missing, the default depends on the version. States: `<game file>[_<slot>].state`, in the first folder of `Dreamcast.SavestatePath`. |
| X1 BOX | `com.izzy2lost.x1box` | `hddPath` in `x1box_prefs.xml`. Its second core works on a copy, `private/hakux/hdd`. While `.x1box-sync` is there, that copy has changes that are not in the image, so the sync waits. Without an image, the folder is the drive, as in hakuX. So the layout depends on the setting, and the two have different tags. If the player adds an image later, SaveHalla asks which save to keep. |
| Gopher64 | `io.github.gopher64.gopher64` | `data/data/saves/<name>-<SHA-256 of the game>.eep`, `.sra`, `.fla`, `.mpk`. SaveHalla shows these to sigil under its `mupen64plus_standalone` names, with the bytes of `.sra` and `.fla` turned around, as Gopher64 has them in the other order. Sigil needs a game name for a new save, and SaveHalla gives it the name from the game's header. The hash is of the full game, so SaveHalla keeps it after the first time. States in `data/data/states`. |
| Joey64 | `com.joeysretro.joey64` | `private/saves/<game>.srm`. With a data folder (`tree` in `data_folder.xml`), the save there is the real one, and the one in `private` is a working copy that Joey64 can push later. If the two are different, the sync waits until Joey64 has pushed its copy. A data folder can use `.eep`, `.sra`, `.fla` and `.mpk` files (RMG names) in place of `.srm`. |
| Lemuroid | `com.swordfish.lemuroid` | `data/saves/<game>.srm`. States: `data/states/<core>/<game file>.slot<n>` and `.state`. Each system has one core. Only Nintendo DS has a choice, and there the newest save file is the one in use. The automatic `.state` does not sync, as Lemuroid can load it in place of a newer save. Some cores (Dolphin, ARMSX2, PPSSPP, Citra) keep their own folders, which are not synced until they are confirmed. |
| SeedlessDS | `com.seedlessds.app`, and `.playstore` | `_SaveLocation` in `seedless_config.xml`: beside the game (default), app storage (`private/SeedlessDS`), or the folder `_SaveFolder`. The file is `<game>.dsv`, or `.sav` with its raw format on. A profile other than Default has its own settings file and a subfolder. If the folder cannot be written, it uses app storage. States: `<game>_<slot>.dss`. |

### Apps that run games without an emulator

| App | Packages | Where the saves are | Shown to sigil as |
|---|---|---|---|
| 3comp | `io.github.exaltds` | `private/savedata/<ID>/user/savedata/<program ID>`, with `<program ID>.format` beside it. These are the same bytes as Azahar's `00000001` folder and `00000001.metadata`. Extra data: `extdata/<ID>` and `.format`. | `azahar` |
| Pocket Native | `io.github.pocketnative` | `saves/<ID>/user/savedata/<ID>` and `.format`, below `PocketNative` on each storage volume if it has access to all files, and below `data` on each volume. Extra data as in 3comp. | `azahar` |
| ctrnative | `fr.portnatif.ctrnative` | `<game>/user/savedata/<ID>` and `user/extdata/game/<ID>`. For Super Mario 3D Land, the game's folder is the base folder. | `azahar` |
| Vita Native | `dev.vitanative.library` | `private/games/<ID>/fs/savedata-<profile>`. Older versions: `savedata0`. "Patched Play" has separate saves, which SaveHalla does not read at first and tells the player about. | `FolderUnit`, with its own tag, as its slot files have other names than those of Vita3K |
| WiiDS | `io.github.maddex712.wiids` | Mario Kart Wii: `private/WiiCompiled/NAND`. New Super Mario Bros. Wii: `data/nsmbw/NAND`. `Config.toml` can move a NAND. | `dolphin_standalone` |
| WiiDS, other games | | Galaxy: its NAND, its slot copies and `GalaxyData/saves`, all together. The bytes are in a different order than on a Wii. Sunshine: `data/sms/saves/card-a`, in WiiDS's own card format. | `FolderUnit`, with its own tag |
| PokeDaisy | `com.pokedaisy.app` | Game Boy to DS: a folder for that one game, then the saves folder, then the "also look in" folders. A DS game looks beside the game first. 3DS: `n3ds/sdmc`, or the folder that the player selected. Fan games for computers are left out. | the format of each console |

The extra data of a 3DS game is part of its save, because some games keep progress there.

WiiDS mods (Retro Rewind, Eclipse, Kaizo Galaxy) have the same game ID as the original, but their saves are different. SaveHalla does not sync them, and tells the player. For its other games (Double Dash, Pokémon XD, Brawl, Resident Evil 4), SaveHalla adds those whose folder is confirmed in the released version, and names the rest in the docs.

3comp can sync with Azahar by itself, and Joey64 can do so with RetroArch. 3comp compares the contents of the two saves and changes nothing when they are the same, and so does SaveHalla. So the two can work at the same time, and SaveHalla has no rule for this. Check the same for Joey64 in its pull request.

PokeDaisy needs places and `fileSaves` at the same time, which the sync does not allow now. So it comes near the end.

### Apps that need SaveHalla's packer

| App | Packages | The save of one game |
|---|---|---|
| Play! | `com.virtualapplications.play` | The folders in `private/Play Data Files/vfs/mc0` that start with the game's serial. They have no PCSX2 index, so sigil cannot read them as a card. States: `<executable>.st<slot>.zip`. |
| PICO-8 | `io.wip.pico8` | A file in `Documents/pico8/data/cdata`. The cartridge's own code names it, not its file name. |
| ScummVM | `org.scummvm.scummvm` | The files that start with the target's name, in `savepath` of `scummvm.ini`. A target can have its own `savepath`. The target's `path` gives the game's folder, and so the game in RomM. |

For PICO-8, SaveHalla asks the player which game a save belongs to, with the question that it has now for saves that it cannot name.

### Nightly versions

Eden Nightly is `dev.eden.eden_nightly` in the pack, and SaveHalla has only `dev.eden.eden_emulator.nightly`. So it does not find Eden Nightly today. Keep both names.

Also add `org.ppsspp.ppsspplegacy` and RetroArch's `.quest` build. For each other emulator, look at its build files and its release APK. Debug builds are left out, except Xbox-Mali's.

## "Use in another emulator"

Add a pair only with a case in `SaveFamiliesDeviceTest` that copies a save in both directions:

- Switch: `citron` and `lemon` join `eden` and `peanuts`
- 3DS: Azahar, Citra MMJ and the three native apps
- N64, Dreamcast, Wii, Wii U, PS2, Vita, Xbox and Xbox 360, for the apps whose sigil units are the same

## The three bugs

- **Status bar icons (w5jm):** `MainActivity` asks for the dark style of both system bars, so the icons are always light.
- **A button label (j76s):** the legend gets what has the focus: a problem, a console heading or a game. A heading gives "A Open" or "A Close". The bottom screen uses the same value. A heading that the player touches takes the focus and shows it, as a game row does.
- **Save sent twice (g28h):** SaveHalla notes a save that came as a copy from another emulator. While that copy is unchanged, it takes no part in the sync, and the emulator it came from sends it for both. If that emulator sends a newer save first, the copy never goes to RomM. If that emulator is turned off, or does not send the save within an hour of the first sync that waits, the next sync sends the copy. The device test closes the game two times without a wait between them.

## How each app is confirmed

One checklist in `CONTRIBUTING.md`, for each app that is added:

1. packages, and who signs the release
2. save folder, and each setting that moves it
3. folders and settings for one game
4. profiles
5. save format and file names, and the sigil layout
6. states, their names, and which builds can load them
7. when the app writes the save, and if it writes again when it closes
8. game folders and file types

Tests:

- One test loads all definitions: each family resolves, no package is in two definitions without a label, all paths follow the package, and the list in the loader has each file. All definitions that SaveHalla has now give the same result as before.
- A fixture and a `DefinitionFixturesTest` case for each app, made from small files. Each setting that moves saves has a case.
- A copy of a real save goes out and back for each new place and unit, and the bytes are the same.
- The release build is tested on the Thor for each app that runs there, with the user's permission and a backup first. Valhall Native and Xbox-Mali may not run there. The docs say "not tested on a device" for each app that was not.

## Order of the work

One release, 0.1.0-alpha.14, in these pull requests:

1. the three bugs
2. families, `Setting`, paths, places and sources, with the definitions that SaveHalla has now. 3comp goes in here as the proof that a place works for a new app.
3. the relatives, the nightly versions, labels, and states and slots for each app
4. `fileSaves` with SeedlessDS, Joey64 and Lemuroid, then Flycast and Gopher64
5. Pocket Native, ctrnative, Vita Native and WiiDS's Dolphin games
6. `FolderUnit` with Play!, PICO-8, ScummVM and WiiDS's other games
7. X1 BOX
8. PokeDaisy
9. `CONTRIBUTING.md`: the checklist, and how to add a fork with one file

Then the Thor test, and the release after the user's approval.

## Left to the builder

- The names of fields and classes.
- If X1 BOX's drive image can be read and written in parts through the helper. A raw image is 8 GB, so SaveHalla must not copy it at each sync. If it cannot, X1 BOX waits for a fix and the user decides.
