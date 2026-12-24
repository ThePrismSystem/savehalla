# SaveHalla

[![codecov](https://codecov.io/gh/ThePrismSystem/savehalla/graph/badge.svg?token=EJ2WKY4553)](https://codecov.io/gh/ThePrismSystem/savehalla)

SaveHalla uploads the saves and save states of your Android emulators to
[RomM](https://github.com/rommapp/romm) when you close a game, so you have a backup
and can pick the game up on another device. You launch games the way you do now, from
the emulator or from any launcher. With two-way sync on, SaveHalla also brings newer
saves from RomM back to the device, and asks first when you start a game.

Many emulators keep their saves under `Android/data` or in their private folder,
where other apps can't read them. SaveHalla reads them with root, through a small
helper process that takes requests from SaveHalla only. In Back up only mode it never
changes a save on the device. In two-way sync it writes the saves it brings from RomM,
after keeping a copy of the files they replace.

## What it needs

- Android 11 or later with root: Magisk, KernelSU or APatch, or the root service in
  the AYN Thor's firmware.
- A RomM server, version 5.5 or later.

## Supported emulators

| Emulator | Systems |
|---|---|
| Dolphin | GameCube, Wii |
| Eden, including Eden Duo | Switch |
| Azahar | 3DS |
| DuckStation | PlayStation |
| ARMSX1 | PlayStation |
| NetherSX2 and ARMSX2 | PlayStation 2 |
| PPSSPP, including PPSSPP Duo | PSP |
| Vita3K | PS Vita |
| aPS3e | PS3 |
| ARMSX3 | PS3 |
| Cemu | Wii U |
| hakuX | Xbox |
| XenDroid | Xbox 360 |
| Peanuts | Switch |
| Asterwake | Switch 2, Switch |
| Banana Native | Switch 2 |
| WatermelonDS | Nintendo DS |
| RetroArch | Game Boy, Game Boy Color, Game Boy Advance, Nintendo 64, Nintendo DS, Mega Drive, 32X, Master System, Game Gear, Sega CD, PlayStation, PSP, Saturn, Dreamcast |

[docs/emulators.md](docs/emulators.md) has each one's packages and where it keeps its
saves and save states. Other emulators you have installed are listed on the Emulators
screen as not supported yet.

## Install

Download `savehalla-<version>.apk` from the
[latest release](https://github.com/ThePrismSystem/savehalla/releases/latest) and
install it. The release also has the APK's SHA-256, which you can check with
`sha256sum -c savehalla-<version>.apk.sha256`.

Then open SaveHalla and go through setup:

1. Type your RomM address. SaveHalla shows a link and a QR code to RomM's approval
   page; open either on a phone or computer where you're signed in to RomM and
   approve SaveHalla. The address is the only thing you type on the device.
2. Start the root helper with whichever root your device has.
3. Allow access to files and add the folders your games are in. SaveHalla reads the
   game files to tell which RomM game each one is.
4. Turn on the emulators to back up, then start backing up.

From then on, closing a game uploads the saves and save states that changed. The
Status screen shows each game's copy on the device next to the one in RomM.

## How it works

[docs/how-it-works.md](docs/how-it-works.md) covers the helper, how it starts, what it
can read and write, two-way sync, older versions, how SaveHalla tells which game a file
is, game uploads, and what it sends to RomM. [docs/emulators.md](docs/emulators.md)
lists the emulators and where each keeps its saves.

## Status

SaveHalla has no release yet. All three phases of the design are built: it backs up
saves and save states to RomM, brings newer ones back with two-way sync, restores
older versions, and can upload games RomM doesn't have. The design is in
[docs/superpowers/specs/2026-12-22-savehalla-design.md](docs/superpowers/specs/2026-12-22-savehalla-design.md)
and the plans are in [docs/superpowers/plans/](docs/superpowers/plans/).

## Development

Every check CI runs comes from a script under `scripts/`, and each CI job runs one
step of one script. Before pushing, run each script with `all`, starting with
`scripts/check-base.sh all`, then `scripts/check-shell.sh all` and
`scripts/check-android.sh all`. The Android checks need JDK 17 and the Android SDK.

`scripts/check-android.sh device` runs the instrumented tests on a google_apis
emulator, with the helper started as root. When the RomM test server is up
(`scripts/romm-test-server.sh up`), they include an end-to-end test: it goes through
setup, opens and closes a stand-in emulator, and checks that its save and save state
reached RomM.

## Support

If SaveHalla is useful to you, you can support it on
[Ko-fi](https://ko-fi.com/theprismsystem).

## Licenses

The code is under the [MIT License](LICENSE). The app includes:

- argosy-sigil 2.0.0, unmodified, under the Mozilla Public License 2.0. Its license
  and third-party notices are in
  [android/app/src/main/assets/licenses](android/app/src/main/assets/licenses).
- [Figtree](https://github.com/erikdkennedy/figtree), under the SIL Open Font
  License 1.1.
- [libsu](https://github.com/topjohnwu/libsu), under the Apache License 2.0.
- [ZXing](https://github.com/zxing/zxing), under the Apache License 2.0.
- The Ko-fi icon from [Simple Icons](https://simpleicons.org), under CC0 1.0.
