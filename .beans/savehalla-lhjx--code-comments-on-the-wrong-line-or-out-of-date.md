---
# savehalla-lhjx
title: Code comments on the wrong line or out of date
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:13:09Z
parent: savehalla-o9ym
---

PR 7: Docs, comments and cleanup. Found by: Comments and docs review (comments 1, comments 2, comments 3, comments 4, comments 5, comments 6, comments 7, comments S2, comments S4, comments S5, comments S6, comments S7, comments S8, comments S9, comments S10, comments S15, comments S16).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Comments and docs review 1: Misplaced KDoc on `NONE` (helper server)

- `app/helper/HelperServer.kt:259`
- Says: `/** The script AYN's firmware runs as root at boot. */`, sitting on `val NONE = ByteArray(0)`.
- Code: `NONE` is the empty payload. The boot script is `BootLine.SCRIPT = "/data/boot_start.sh"` at line 268.
- Fix: move the KDoc to `BootLine.SCRIPT`. Drop it from `NONE`, or write "An empty payload".

### Comments and docs review 2: Misplaced KDoc on `NONE` (request handler)

- `core/helper/HelperRequestHandler.kt:137`
- Says: `/** As deep as sigil lists a save root. */`, sitting on `private val NONE = ByteArray(0)`.
- Code: this file has no depth constant. Callers pass the walk depth, which `FolderWalk.MAX_DEPTH` (12) caps. The comment is left over from a constant that was removed or moved.
- Fix: delete it. If a depth constant needs this note, put it on `EmulatorSync.MAX_DEPTH`.

### Comments and docs review 3: Misplaced, stale KDoc on `CLIENT`

- `core/romm/RommClient.kt:146`
- Says: `/** What SaveHalla asks for at sign-in: reading the library and writing saves. */`, sitting on `private const val CLIENT = "SaveHalla"`.
- Code: `CLIENT` is the client name sent in `DeviceInitDto`. The scopes now live in `core/signin/SignInScopes.kt`, and they cover more than "reading the library and writing saves": `devices.*`, plus `roms.write` and `tasks.run` when game uploads are on.
- Fix: replace it with "The client name RomM shows for this device", or delete it.

### Comments and docs review 4: Wrong relation to the helper's hold limit

- `app/work/WakeReceiver.kt:63`
- Says: `// Inside the minute Android gives a background broadcast, and past the helper's hold limit.` (`LIMIT_MS = 55_000`)
- Code: the helper releases an acknowledged hold after `LaunchGate.limitMs = 60_000`, so 55 s comes before that limit, not after it. `LaunchPrompt.ANSWER_MS` says the opposite and is right: "Well inside the helper's one-minute hold and the wake receiver's 55 seconds."
- Fix: "Inside the minute Android gives a background broadcast and the helper's one-minute hold."

### Comments and docs review 5: `installId` described as random

- `core/settings/Settings.kt:11`
- Says: "A random ID made at the first sign-in and kept across sign-outs".
- Code: `SetupSignIn` stores `InstallId.from(androidId)`, which is the SHA-256 of `"savehalla:" + ANDROID_ID`. It falls back to a random UUID only when ANDROID_ID is blank. how-it-works.md:200 describes it correctly.
- Fix: "Made at the first sign-in from a hash of Android's ID for this app (random when there is none), and kept across sign-outs, so RomM sees the same device."

### Comments and docs review 6: Helper command-line usage out of date

- `app/helper/HelperMain.kt:13-15`
- Says: `--starter <su|thor|external> --version <versionCode>`.
- Code: the starter IDs are `su`, `thor` and `script` (`StartFile.STARTER`). `external` is only the default when `--starter` is missing. The boot-script line (`StartCommand.bootLine`) passes no `--version`, and the helper then reports `BuildConfig.VERSION_CODE`.
- Fix: `--starter <su|thor|script> [--version <versionCode>]`, adding that a missing `--starter` reports `external` and a missing `--version` reports the APK's own version code.

### Comments and docs review 7: "Runs the game's emulator again"

- `app/ui/games/WhichGameViewModel.kt:41-43`
- Says: "Keeps the answer, drops the question, and runs the game's emulator again so its saves go to the picked game."
- Code: `SyncEmulatorWorker.enqueue(app, pkg)` queues a sync of that emulator. Nothing is launched. `ConflictViewModel.answer`'s KDoc words this correctly ("runs the emulator's sync").
- Fix: "…and runs the emulator's sync again so its saves go to the picked game."

### Comments and docs review S2: Comments and docs review

`app/ui/status/StatusViewModel.kt:160`: "Counts RomM's versions in this device's slot". It uses `uploadSlot`, which is `autosave` in two-way sync. Suggest "in the slot this device uploads to".

### Comments and docs review S4: Comments and docs review

`core/watch/ProcSnapshot.kt:8`: "for when the event log can't be read". `EventFollower.watch` also calls `read` and `mains` every time to seed the parser and report running processes. Suggest "for the processes already running when a package is watched, and in place of the event log when it can't be read."

### Comments and docs review S5: Comments and docs review

`app/helper/HelperNames.kt:3`: "Both derive them from the app's package." Only `socket()` is derived. The actions, extras and receiver class name are fixed strings, and the component's package comes from `BuildConfig.APPLICATION_ID` in `AppWaker`. Suggest "The socket is named after the app's package; the rest are fixed."

### Comments and docs review S6: Comments and docs review

`core/romm/Redact.kt:5`: "Takes the server's address and the token out of text before it is logged or shown." No production code calls `Redact`; only `RedactTest` does. how-it-works:223 ("Logs leave out the RomM address and the token") holds only because nothing logs RomM traffic. Either wire `Redact` into what is shown or logged (RomM's `detail` reaches the Status screen and notifications through `lastError`), or remove it.

### Comments and docs review S7: Comments and docs review

`app/start/ThorServiceStarter.kt:12`: `the root service AYN ships on the Thor ("Run a script as root")`. The parenthetical is close to the name of the firmware menu that `ScriptStarter` uses ("Run script as Root"). PRODUCT.md and how-it-works keep `PServerBinder` and the menu apart. Suggest naming the service `PServerBinder` there.

### Comments and docs review S8: Comments and docs review

`app/work/SyncGraph.kt:128`: "in the order they're tried". That holds only with no preferred starter. `HelperLauncher.order` puts the preferred one first, then Thor, su, and the script last. Suggest "tried in this order after the preferred one".

### Comments and docs review S9: Comments and docs review

`app/work/SyncEmulatorWorker.kt:41`: "Uploads one emulator's changed saves; enqueued when the emulator closes." It also runs two-way pulls. It is also enqueued when setup starts, by the 6-hour check, after a conflict or "Which game" answer, after a restore and by "upload now". Suggest "Syncs one emulator: uploads, and in two-way sync pulls; enqueued when it closes and whenever a sync is due."

### Comments and docs review S10: Comments and docs review

`app/ui/setup/SignInStep.kt:42`: "The device code on screen…". The tag is on the approval-link text (`device_code_body` with the link), which the end-to-end test reads. Suggest "The approval link on screen, which the end-to-end test reads…".

### Comments and docs review S15: Comments and docs review

`core/helper/HelperMessages.kt:18` and `:21`:
    - `ControlRequest`'s "what to watch and hold, and when to stop" leaves out Ack/Resume, Running, AllowOverlay and SetBootLine.
    - `Hello` says the packages are the emulators "whose folders the app may read". The helper also writes and deletes there.

### Comments and docs review S16: Comments and docs review

`android/fake-emulator/src/main/kotlin/io/github/theprismsystem/savehalla/fakeemulator/WriteSavesActivity.kt:8-9`: "where Dolphin keeps them under its Android/data folder". It writes Dolphin's paths under the stand-in's own Android/data folder (`getExternalFilesDir(null)`), not Dolphin's. Suggest "with Dolphin's layout, under this app's own Android/data folder".

Count: 12 important, 16 suggestions. SECURITY.md has no findings.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Fixed in Task 7.2 (PR 7). Already right by then: restore and launch check for RetroArch and WatermelonDS (PR 3), pcsx2 gamesettings (PR 5), the logo line (PR 10). Redact is left to savehalla-xxxz.
