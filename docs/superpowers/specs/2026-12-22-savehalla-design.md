# SaveHalla: design

SaveHalla is the app's name (chosen 2026-12-22, "for now").

This is the design from before the app was built, and the app changed after that. [How SaveHalla works](../../how-it-works.md) describes the current app.

Visual direction: the Memory card direction from the design canvas.

## Intent

The maintainer plays on an AYN Thor with the regular emulators, the ones that use the game library on the device, and runs a RomM server. They want those emulators' saves in RomM, so they can keep playing on another device and so they have a backup if the handheld is lost or reset. Today that means copying files by hand, and some emulators (Dolphin, for example) keep their saves under `Android/data`, where other apps can't read them.

Success: the player never thinks about saves. Closing a game puts its save in RomM. Picking up the handheld after playing somewhere else offers the newer save before the game loads it.

## Goals

- Sync in-game saves and save states of every supported emulator with RomM.
- Upload as soon as an emulator closes.
- Two modes, picked by the player: backup only (upload) or two-way sync (upload and pull).
- In two-way sync, check RomM when an emulator starts and offer a newer save before the game reads it.
- Work with any launcher (the maintainer uses Cocoon) and with games launched from the emulator itself.
- Keep previous versions when the player asks, for as long as they choose.
- Run on rooted Android 11+ devices, on a stock AYN Thor through its firmware root service, and on other handhelds that have the firmware's "Run script as Root" menu.

## Non-goals

- Changing the emulators. The app works from outside them.
- Syncing anything except saves and states (no settings, no shaders, no ROMs, except the optional upload of games RomM lacks).
- iOS, desktop, or devices without any form of root.
- Replacing Argosy. The two should be able to share saves.

## Anti-goals

These would make it a failure even if it technically works:

- Losing a save. Anything the app overwrites, locally or in RomM, can be brought back.
- Guessing. When a game could be one of several RomM entries, or both sides changed, the app asks.
- Getting in the way of playing: long waits at launch, popups that need a touchscreen, or a notification that can't be quietened.
- Opening a root door for other apps. The helper accepts requests from this app only.

## Constraints

- Kotlin and Jetpack Compose, Material 3, min SDK 30. libsu (Apache-2.0) for `su`.
- Public GitHub repository, MIT licence. The checks match muninn's: detekt, ktlint, Android lint with warnings as errors, Kover at 80% for each test job, Codecov at 90% of changed lines, gitleaks, zizmor, actionlint, typos, markdownlint, Conventional Commits, CodeQL, Scorecard, Renovate with a 7-day wait, and a signed release workflow with a published certificate hash. Scaffold from `~/git/new-repo-templating` (base plus the shell addon) and copy muninn's Android setup, since the template has no Android addon.
- All published text (README, docs, code comments, commit messages, PR text) is written plainly, the way the maintainer's other repositories are.
- No code from GPL projects. Argosy (GPL-3), thor-script-manager (GPL-3), AynRamScript (GPL-3) and SaveScript are references for facts only: save locations, the firmware root service's interface, file formats. The save sync code in the RomM kit (`RomM-On-Demand/android/kit`, all 20 commits by the maintainer) can be relicensed MIT and reused.
- Nothing from the maintainer's private projects goes in this repository.
- RomM 5.5.2 is the server version to support first. The RomM token and server address never appear in logs, crash reports or issues.
- The app never uploads to RomM without the player having signed in and picked a mode.

## Approaches

Three ways were considered for watching emulators and reaching their saves:

- **A. Root watcher (chosen).** A root helper process follows Android's event log, so it sees an emulator start and close as they happen. Close leads to an upload. In two-way sync, a start leads to a pause and a check with RomM. A periodic check catches anything missed. This is the only approach that allows the launch check without extra frameworks.
- **B. Periodic scan only.** Every 15 minutes, look for changed save files. Simplest, but uploads arrive late, there is no launch check, and a save could be copied while the emulator is still writing it.
- **C. LSPosed module.** Hook Android's activity start and hold a launch until the sync is done. The most precise launch check, but it needs LSPosed on top of root, breaks with Android updates and is hard to test.

The maintainer chose A.

## Built on RomM 5.5.2 and sigil

RomM 5.5.2 and argosy-sigil already do much of the work, so SaveHalla uses them instead of writing its own:

- **argosy-sigil 2.0.0** (MPL-2.0, an Android AAR from its GitHub release, used unmodified). It reads a game's ID from its file (`Sigil.extract`), builds the unit of one game's saves that goes to RomM (`Sigil.collect`), writes a downloaded unit back (`Sigil.restore`, Phase 2), and handles shared memory cards and emulator profiles itself. Its file access goes through an interface (`SigilFileAccess`), which SaveHalla implements with the root helper. RomM runs the same library on the server, and Argosy uses it, so the three agree on what a save is.
- **Emulator names** are sigil's layout IDs: `dolphin_standalone`, `eden`, `azahar`, `duckstation`, `armsx1`, `pcsx2_standalone` (NetherSX2, ARMSX2), `ppsspp_standalone`, `vita3k`, `aps3e`, `armsx3`, `cemu`, `peanuts`, `xendroid`, and RetroArch's core names. Each emulator's own settings that change where saves go (Dolphin's `SlotA`, DuckStation's `Card1Type`, PCSX2's `Slot1_Filename`) are passed as sigil options.
- **Sign-in** uses RomM's device sign-in: the app shows a code and a link, the player approves it in RomM's web page, and the app gets a token and a device ID. Scopes asked for: `me.read`, `roms.read`, `platforms.read`, `assets.read`, `assets.write`, `devices.read`, `devices.write`.
- **Uploads** go to `POST /api/saves` and `POST /api/states` with the ROM, the layout ID as `emulator`, the emulator's version as `emulator_version`, the device ID, a slot and the unit's content hash. RomM keeps each slot's history, and `autocleanup` with `autocleanup_limit` sets how many versions it keeps, so the versions setting is a count. RomM answers 409 when another device saved newer since this device last synced, which is how two-way sync finds conflicts.
- **Matching** asks RomM first: `GET /api/roms/by-hash` with the file's MD5, SHA-1 and CRC, then the `title_id` RomM stores for each game (sigil reads it during RomM's scan, and for Switch from the file name).
- **Downloads** (Phase 2) use `GET /api/saves/{id}/content` with `core` set to the layout ID, so RomM converts a save made by another emulator. A shared memory card is merged on the server through `POST /api/saves/{id}/content`.

This replaces the hand-written card parsers and most of the per-emulator file rules below. In backup-only mode the app uploads to a slot of its own, named after the device, so a backup never replaces a save another device made; two-way sync uses the shared slot.

## How it works

### The root helper

One small process, the helper, does everything that needs root. It runs from the app's own APK with `app_process` (`CLASSPATH=<apk> app_process /system/bin <helper main class>`), as root, outside the app's process, so Android's app killer leaves it alone. It stays up until reboot or until the app stops it.

Three starters put it there; the rest of the app doesn't care which one did:

1. **`su`** (Magisk, KernelSU, APatch) through libsu.
2. **AYN's `PServerBinder` service** on a stock Thor. Checked on a Thor with firmware 1.0.0.492: transaction `0` takes a string array `[command, waitFlag]` with no interface token, and the reply is the command's output as a length-prefixed UTF-8 byte array. An ordinary app can call it, and the command runs as root (`u:r:pservice:s0`). That only works because SELinux on the Thor is permissive: it logs the app's lookup and call as denials without enforcing them. From thor-script-manager's README, not tested: output is cut at 64 KiB, and a command much longer than 256 characters returns nothing. The app sends one short command that runs the helper's start script.
3. **The firmware's "Run script as Root" menu** on handhelds without `PServerBinder` (Retroid, for example). The app puts a one-line start file in `Download/<app folder>/`, and the player picks it in that menu. The menu runs files one line at a time, and lines of 256 characters or more fail, so the file is one short line.

At boot, the app's boot receiver starts the helper again with starter 1 or 2. Starter 3 has no boot hook unless the firmware runs `/data/boot_start.sh` (AYN does). If the player turns on "Start at boot" there, the app adds one line to that file, and after a reboot without it, the app's notification says how to start the helper again.

Safety, because on the Thor any app can ask the firmware for root:

- Starters 1 and 2 run the helper straight from the installed APK, which other apps can't write, with one command under 256 characters. Starter 3 needs a file that outlives app updates, so with it the helper's start script and files live in `/data/local/tmp/<app folder>/`, which other apps can't write, and the helper checks their SHA-256 against the APK before it runs. The start file in `Download/` only runs the copy in `/data/local/tmp`.
- The helper listens on a local socket that checks the caller's UID and accepts only this app's.
- The helper offers a fixed set of operations: no "run this command".

Operations:

- List, stat, read and write files and folders, keeping the owner, group, mode and SELinux label the emulator's files had.
- Follow the event log and report emulator process start, process death, and foreground and background changes, for the packages the app watches.
- Hold an emulator as it starts: pause its process (`SIGSTOP`) and resume it (`SIGCONT`).
- Let this app draw over other apps, for the launch popup.
- Read an installed app's version name.
- Wake the app (start its service) when something needs it.

### Watching emulators

The helper watches the event log (`logcat -b events`; tags such as `am_proc_start`, `am_proc_died`, `wm_on_resume_called`, `wm_on_paused_called`; the exact tags differ between Android versions and must be checked on Android 11 to 15). If the event log isn't readable, it falls back to checking `/proc` every 2 seconds.

- **Close.** When a watched emulator's process dies or stays in the background for 30 seconds, the helper waits until its save files have gone 2 seconds without a change, then wakes the app to sync that emulator's changed games.
- **Start (two-way sync only).** The helper holds a watched emulator as it starts, before the game reads its save: on a cold start once the new process has attached (`am_proc_bound`), and on a warm start when an emulator that counted as closed creates an activity again (`wm_create_activity`). The helper pauses the process itself, so the hold lands within about 50 ms, then tells the app, waking it if needed. The app asks RomM about the games that emulator can open, one request per platform. If nothing is newer, the helper resumes the emulator; the whole check should stay under 2 seconds, and on a slower network the game starts with the device's save. If RomM has a newer save, the launch popup asks. A hold lasts at most 60 seconds, and the helper resumes the emulator by itself if the app doesn't answer within 3 seconds. A button press while a held emulator has no window makes Android report an app as not responding after 5 seconds, so a hold longer than the quick check always has the popup up.
- **Periodic check.** Every 6 hours, and when the screen turns on, the app compares every matched game with RomM. In two-way sync it pulls newer saves for emulators that aren't running and asks about conflicts through a notification.

### Notification

- Default: a permanent notification from the app's foreground service shows the sync state ("All saves in RomM", "Uploading Tears of the Kingdom", "2 need an answer").
- Setting "Only when needed": no permanent notification. The helper does the watching, and the app shows a notification only when it needs an answer or something failed. Uploads run as expedited background work, which needs no notification on Android 12 and later. On Android 11 that work shows a short notification while it runs.

### Emulator definitions

Each emulator is one JSON data file in the app, so adding one means adding a file and a test. A definition says:

- the packages it covers (from muninn's catalog of 31 emulators; DuckStation and ARMSX1 included);
- its sigil layout ID, which is also its emulator tag in RomM;
- the platforms and file extensions it opens;
- its save root, with placeholders for the user's storage, `Android/data/<package>` and `/data/data/<package>`, and where to read the emulator's own settings to find a folder the player changed;
- which of the emulator's settings become sigil options (Dolphin's `SlotA`, DuckStation's `Card1Type`);
- the state files per slot, as a pattern with the game's ID in it.

sigil decides which files belong to a game, whether a save travels raw or as a zip, and what to take off a shared memory card.

The first build covers the emulators on the maintainer's Thor. A test checks each definition against a fixture folder laid out like the real emulator.

### Finding and matching games

The app reads the game folders the player adds (reading each emulator's own game folders from its settings comes later). Game files sit in shared storage, so the app asks for Android's "All files access" to read them; it never writes there. It reads each file's game ID with sigil and hashes the file once, keeping both, keyed by path, size and modified time, so a large Switch game isn't read again unless it changes. Files over 256 MiB are hashed only when their ID gives no single match.

Matching a local game to RomM, in order:

1. The file's hash matches a RomM file's hash.
2. The game ID and region from the file's header match a RomM game. For Switch files that need keys to read, the title ID comes from the file name, the emulator's own game list cache, or the save folder.
3. The title matches.

If more than one RomM game fits, the app asks ("Which game is this?") and remembers the answer. Another region counts as another game, because its saves usually don't work there. A different revision of the same game matches, and the first sync tells the player the revisions differ.

Games RomM doesn't have: listed as "Not in RomM". With the setting "Upload games RomM doesn't have" (off by default), the app uploads the game file to RomM and then syncs its saves.

### Syncing

The sync logic comes from the RomM kit: compare the device's copy, RomM's newest copy and the copy both last agreed on, each by content hash, and decide between nothing, upload, download and conflict.

- **Backup only:** upload when the device's copy changed. Never write to the device.
- **Two-way sync:** upload or pull as the comparison says. A conflict (both changed) goes to the player: keep this device's save, keep RomM's, or decide later.
- **Shared slot:** two-way sync uses the slot `autosave`, the one Argosy and RomM's own device sync treat as a game's current save. Backup-only mode keeps its slot named after the device.
- **Raw files:** a save that is one file goes to RomM as that file, named the way the emulator names it, so RomM's web player and other devices can use it. A folder save goes as a zip.
- **States:** each slot uploads as its own file, tagged with the emulator and its version. A state only comes down to the same emulator, and the app warns before pulling one made with another version.
- **Saves made elsewhere:** an in-game save from another emulator for the same game is pulled when the definitions say the files are compatible (RetroArch's `.srm` from RomM's web player, for example).
- **Argosy:** where Argosy has a convention for names and emulator tags in RomM, this app follows it, so Argosy on another device can use the saves. The builder reads Argosy's source for the convention (facts only) and records it in the repository's docs.
- **Shared memory cards:** sigil collects one game's saves off the card, and RomM merges a downloaded save back into the card.

### Versions and safety copies

- Setting "Keep previous versions": off (RomM keeps 1), or the last N versions (default 10). RomM keeps them through `autocleanup_limit`, so they survive losing the device.
- Before a pull replaces a save on the device, the replaced files go to the app's storage for 30 days.
- The Versions screen restores any kept version to the device, after the same safety copy.

### Signing in

The player types the RomM address, and the app checks that the server runs RomM 5.5 or later. Then it uses RomM's device sign-in: the app shows a code, a link and a QR code of the link, the player approves the device in RomM in a browser where they're signed in, and the app receives a token and a device ID. The token is stored encrypted with a key in the Android Keystore. The token and the server address are kept out of logs.

### Screens

The look follows the Memory card direction: deep indigo, light Figtree headings over Roboto, console blue for filled slots and primary actions, amber only for "needs an answer", and standard Material 3 controls. Everything works with a gamepad and with touch, with a face-button legend along the bottom of each top-screen view.

- **Status** (the one that matters most): a one-sentence summary, the games that need an answer, then recent syncs, each with the two-slot meter (this device, arrow, RomM), and a right-hand column for the focused game.
- **Games:** every matched game by emulator, with filters for "needs an answer", "not in RomM" and "not matched".
- **Emulators:** each installed emulator, whether a definition covers it, where its saves are, and a switch to watch it.
- **Settings:** mode, notification, versions to keep, upload games RomM doesn't have, root starter and "Start at boot", RomM account.
- **Launch popup:** over the starting emulator, answered with A (pull RomM's save) or B (keep this device's), with the two slots side by side.
- **Conflict choice** and **Which game is this?**: full-screen choices with the candidates side by side.
- **First setup:** sign in to RomM, start the helper (the right starter for the device), pick the mode, pick the emulators.
- On the Thor's bottom screen: the focused game's two slots, large, plus the face-button legend. Other devices have one screen and show the column instead.

## Spike results

Run on 2026-12-23 on a Thor (Android 13, firmware 1.0.0.492) with DolphinCS and one GameCube game. The launch check above follows from them.

1. The event log reports a start well before the game reads its save. `am_proc_start` came 20 to 50 ms after the launch and `am_proc_bound` about 20 ms later. Started cold, Dolphin opened the game about 0.8 seconds and its memory card about 0.9 seconds after its process started. A pause sent on the event landed 20 to 30 ms after it. On a warm start there is no process start; `wm_create_activity` for the game's activity comes first, and Dolphin opened the game about 190 ms later.
2. Paused at `am_proc_start`, Dolphin survived 8 seconds, and at 10 seconds Android killed it ("start timeout": the process hadn't attached). Paused at `am_proc_bound`, it survived 30 and 60 seconds; paused on a warm start, 30 seconds. Each time the game then ran normally.
3. A focusable overlay window showed 60 ms after the pause, took input focus, and got `KEYCODE_BUTTON_A` from the Thor's built-in controller while Dolphin was paused. A button press during a pause with no such window led to an "app not responding" report against the launcher after 5 seconds.
4. Starting again works (stop the held process, write a save, start the same intent, and Dolphin read the new file a second later), but the helper can't rebuild a launcher's intent: the event log and the recent apps list leave out its extras. Holding after the process attaches makes the restart unnecessary, so the design drops it.
5. `PServerBinder` is there and runs commands as root for an ordinary app (see the starters above).

## Phases

1. **Backup.** Repository scaffold and checks; the helper with the `su` and `PServerBinder` starters; RomM sign-in; definitions for Dolphin, Eden, Azahar, DuckStation, ARMSX1, NetherSX2 and ARMSX2, and PPSSPP, checked against the packages on the maintainer's Thor; matching by hash, then ID, with "Which game is this?" when several RomM games fit; upload on close, plus a check every 6 hours for anything missed; backup-only mode; the status, games, emulators and settings screens; both notification settings. Saves on a shared memory card upload in this phase, since sigil collects them.
2. **Two-way.** Pulls, the conflict choice, the periodic check's pulls, safety copies, and the launch check once the spike is done.
3. **The rest.** Versions and restore, uploading games RomM doesn't have, writing to shared memory cards, matching by title, the remaining emulators (RetroArch, Vita3K, aPS3e, ARMSX3, Cemu, XenDroid, Peanuts), game folders read from emulator settings, the "Run script as Root" starter, and the Thor's bottom screen.

RetroArch can sync its own saves with RomM: RomM 5.4 and later serve RetroArch's cloud sync over WebDAV at `/api/sync/retroarch/`. SaveHalla reads `retroarch.cfg`, and when `cloud_sync_enable` is on, `cloud_sync_driver` is `webdav` and `webdav_url` points at the signed-in RomM server under that path, it tells the player RetroArch already syncs with RomM and leaves it alone. `cloud_sync_sync_save_files` and `cloud_sync_sync_save_states` say which of the two RetroArch covers.

## Testing

- Unit tests for the sync decisions, matching, definitions (against fixture folders), the zip and raw paths, version pruning, and the helper's request checks.
- Integration tests against a local RomM 5.5.2 container: sign-in, upload, list, download, versions, pruning, conflict.
- Instrumented tests on an x86 emulator with a fake emulator app that writes saves, for the watcher, the helper (through `su` on a rooted emulator image) and the screens.
- On the Thor: the spike, then each phase checked with the real emulators before its release.

## Left to the builder

- The helper's socket protocol and how the app authenticates to it.
- The exact event log tags per Android version, and the `/proc` fallback.
- Argosy's naming convention in RomM.
- Reading Switch title IDs without keys.
- Retry and back-off for uploads when RomM can't be reached (uploads wait and retry, and the status screen says so).

## Calls made by the designer

The maintainer didn't decide these; they are the designer's calls and can be changed:

- Minimum Android 11 (SDK 30).
- The helper's safety rules: files in `/data/local/tmp`, a hash check before it runs, callers checked by UID, a fixed list of operations.
- The boot receiver starts the helper through `PServerBinder` or `su`; `/data/boot_start.sh` is only used for the "Run script as Root" starter.
- An emulator counts as closed when its process ends or it stays in the background for 30 seconds; files must be quiet for 2 seconds before upload.
- The launch check has a 2-second budget. On a slow network the game starts with the device's save, and a notification follows if RomM turns out to be newer. After the spike: a hold waiting for an answer lasts at most 60 seconds, and the emulator is never restarted.
- The periodic check runs every 6 hours and when the screen turns on.
- "Keep previous versions" defaults to the last 10, stored in RomM, and pruning touches only this app's uploads. Safety copies stay 30 days.
- A different revision of the same game matches, with a note on the first sync.
- Emulator tags are sigil's layout IDs, the names RomM and Argosy use. Backup-only mode uploads to a slot named after the device.
- The phase order, and what the Thor's bottom screen shows.
- Like muninn, the repository commits its design documents, so nothing private goes in them.
- Device sign-in instead of a password, because it gives RomM a device ID and needs no typing on a handheld.
- "All files access" to read game files, since sigil reads them by path.
- Starters 1 and 2 run the helper from the APK; the `/data/local/tmp` copy comes with starter 3.
- "Which game is this?" moved to Phase 1, so a backup never skips a game for lack of an answer.
- A 6-hourly check in Phase 1 uploads anything a missed close left behind.
- Files over 256 MiB are hashed only when their game ID gives no single match, so the first scan of a large library takes minutes instead of hours.
- Game folders come from the player in Phase 1.

Phase 3 notes, where building it changed one of these calls or the design above:

- Starter 3 runs the helper from the APK with the same start command as the other two. The `/data/local/tmp` copy with a hash check wouldn't protect the start file in `Download/`; the app rewrites that file whenever its line differs, and the boot line lives in `/data/boot_start.sh`, which only root can write.
- Shared memory cards: sigil merges RomM's save into the card on the device, so RomM's merge endpoint isn't used.
- Game folders also come from each watched emulator's settings, and games installed inside an emulator's folder are read through the helper.
- A title match needs the regions both names give to agree, and the Games screen marks it "Matched by name".
- The Thor's bottom screen shows the Status screen's column for the selected game (its two slots large, its details and the button legend) while the Status screen is open, and the Status screen drops the column meanwhile.
- Game uploads need only `roms.write`; without `tasks.run` the game waits for RomM's own scan. They run on unmetered networks twice a day, and skip multi-disc playlists, folder games and installed games.
- Versions of RetroArch games can be listed but not restored.

## Open

- Release signing: a new keystore for this app and its GitHub secrets, set up with the maintainer's go-ahead.
