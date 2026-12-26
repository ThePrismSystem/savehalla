# ![SaveHalla: emulator saves, synced with RomM](docs/images/logo.svg)

[![Support me on Ko-fi](https://img.shields.io/badge/Support_me_on_Ko--fi-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/theprismsystem)

[![Latest release](https://img.shields.io/github/v/release/ThePrismSystem/savehalla?include_prereleases&sort=semver&label=release)](https://github.com/ThePrismSystem/savehalla/releases)
[![Downloads](https://img.shields.io/github/downloads/ThePrismSystem/savehalla/total)](https://github.com/ThePrismSystem/savehalla/releases)
[![Android checks](https://github.com/ThePrismSystem/savehalla/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/ThePrismSystem/savehalla/actions/workflows/android.yml)
[![codecov](https://codecov.io/gh/ThePrismSystem/savehalla/graph/badge.svg?token=EJ2WKY4553)](https://codecov.io/gh/ThePrismSystem/savehalla)
[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/ThePrismSystem/savehalla/badge)](https://scorecard.dev/viewer/?uri=github.com/ThePrismSystem/savehalla)
[![OpenSSF Best Practices](https://www.bestpractices.dev/projects/18691/badge)](https://www.bestpractices.dev/projects/18691)
[![License: MIT](https://img.shields.io/github/license/ThePrismSystem/savehalla)](LICENSE)
![Android 11 or later](https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white)
![Root required](https://img.shields.io/badge/root-required-E05D44)

SaveHalla uploads your Android emulators' saves, and for some emulators the save states, to
[RomM](https://github.com/rommapp/romm) when you close a game, so you have a backup
and can pick the game up on another device. You launch games the way you do now, from
the emulator or from any launcher. With two-way sync on, SaveHalla also brings newer
saves from RomM back to the device, and asks first when you start a game.

Many emulators keep their saves under `Android/data` or in their private folder,
where other apps can't read them. SaveHalla reads them with root, through a small
helper process that takes requests from SaveHalla only. In Back up only mode it changes
a save on the device only when you restore an older one. In two-way sync it writes the saves it brings from RomM,
after keeping a copy of the files they replace, which the Versions screen can put back.

> [!WARNING]
> SaveHalla needs root, and its helper runs as root to read your emulators' save
> files and, in two-way sync, to write them. Use it at your own risk. It comes with no
> warranty, so keep your own copy of any save you can't afford to lose.
>
> SaveHalla is an unofficial project. It isn't affiliated with or endorsed by AYN,
> RomM, or the developers of any emulator it supports, and their names and trademarks
> belong to their owners. Only download SaveHalla from this repository's
> [Releases](https://github.com/ThePrismSystem/savehalla/releases) page.

## Screenshots

The screenshots show sample games on a screen the size of the AYN Thor's top screen.

| Status | Games |
|---|---|
| ![Status screen saying every save is in RomM, with recent uploads and the selected game's copy on the device next to the one in RomM](docs/screenshots/status.png) | ![Games screen listing games by emulator, with how each was matched to a RomM game](docs/screenshots/games.png) |
| Emulators | Settings |
| ![Emulators screen listing each emulator's version, game count and save folder, with a switch to back it up](docs/screenshots/emulators.png) | ![Settings screen with the sync mode, notification, versions to keep, game folders and the helper's status](docs/screenshots/settings.png) |
| Both saves changed | Versions |
| ![Question shown when a game's save changed on the device and in RomM, asking which one to keep](docs/screenshots/conflict.png) | ![A game's earlier saves in RomM, each with the device it came from and a Restore button](docs/screenshots/versions.png) |

## What it needs

- Android 11 or later with root: Magisk, KernelSU or APatch, the root service in the
  AYN Thor's firmware, or a firmware's Run script as Root menu.
- A RomM server, version 5.5 or later.

## Supported emulators

| Emulator | Systems | Save states |
|---|---|---|
| Dolphin | GameCube, Wii | Yes |
| Eden, including Eden Duo | Switch | No |
| Azahar, including Azahar RF | 3DS | Yes |
| DuckStation | PlayStation | Yes |
| ARMSX1 | PlayStation | No |
| NetherSX2 and ARMSX2 | PlayStation 2 | Yes |
| PPSSPP, including PPSSPP Duo | PSP | Yes |
| Vita3K | PS Vita | No |
| aPS3e | PS3 | No |
| ARMSX3 | PS3 | No |
| Cemu | Wii U | No |
| hakuX | Xbox | No |
| XenDroid | Xbox 360 | No |
| Peanuts | Switch | No |
| Asterwake | Switch 2, Switch | No |
| Banana Native | Switch 2 | No |
| WatermelonDS | Nintendo DS | Yes |
| RetroArch | Game Boy, Game Boy Color, Game Boy Advance, Nintendo 64, Nintendo DS, Mega Drive, 32X, Master System, Game Gear, Sega CD, PlayStation, PSP, Saturn, Dreamcast | Yes |

[docs/emulators.md](docs/emulators.md) has each one's packages and where it keeps its
saves and save states. Other emulators from SaveHalla's catalog that you have installed are
listed on the Emulators screen as not supported yet.

## Install

Download `savehalla-<version>.apk` from the
[Releases page](https://github.com/ThePrismSystem/savehalla/releases) and install it.
Each release also has the APK's SHA-256, which you can check with
`sha256sum -c savehalla-<version>.apk.sha256`. Every release is signed with the same
certificate, whose SHA-256 is:

```text
e358c2ebd313db3a20d23e8dea112aaf20d5ac2a2726ea55fcc222a48109727c
```

`apksigner verify --print-certs savehalla-<version>.apk` shows it, and apps such as
AppVerifier can check it for you.

Each release also has a Sigstore signature, `savehalla-<version>.apk.sigstore.json`, made by
this repository's release workflow. [cosign](https://github.com/sigstore/cosign) checks that
the APK came from there:

```sh
cosign verify-blob savehalla-<version>.apk \
  --bundle savehalla-<version>.apk.sigstore.json \
  --certificate-identity-regexp '^https://github\.com/ThePrismSystem/savehalla/\.github/workflows/(release|sign-release)\.yml@' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com
```

Releases after 0.1.0-alpha.2 also have SLSA provenance, `savehalla-<version>.apk.intoto.jsonl`,
a signed record of the workflow, commit and tag that built the APK.
[slsa-verifier](https://github.com/slsa-framework/slsa-verifier) checks it:

```sh
slsa-verifier verify-artifact savehalla-<version>.apk \
  --provenance-path savehalla-<version>.apk.intoto.jsonl \
  --source-uri github.com/ThePrismSystem/savehalla \
  --source-tag v<version>
```

[Obtainium](https://obtainium.imranr.dev/) can install SaveHalla and keep it up to
date. Add `https://github.com/ThePrismSystem/savehalla` there as an app and turn on
Include prereleases, since every alpha is a prerelease.

Then open SaveHalla and go through setup:

1. Type your RomM address. SaveHalla shows a link and a QR code to RomM's approval
   page; open either on a phone or computer where you're signed in to RomM and
   approve SaveHalla. The address is the only thing you type on the device.
2. Start the root helper with whichever root your device has.
3. Allow access to files and add the folders your games are in. SaveHalla reads the
   files of games that have saves to tell which RomM game each one is.
4. Turn on the emulators to back up, then start backing up.

From then on, closing a game uploads the saves that changed, and the save states of the
emulators marked Yes above. The
Status screen shows each game's copy on the device next to the one in RomM.

## If something goes wrong

- The notification or the Status screen says the helper stopped: closed games aren't
  uploaded until it runs again. Open SaveHalla and press Start helper on the Status
  screen.
- Uploads are waiting for RomM: SaveHalla keeps them and sends them once RomM can be
  reached. If RomM opens in a browser on the same device, check that no VPN or
  firewall app blocks SaveHalla.
- RomM didn't accept the device's sign-in: open SaveHalla and sign in again. Saves
  already in RomM stay there.
- A game shows as not in RomM: its saves stay on the device until the game is in
  RomM. Add it to RomM, or turn on Upload games RomM doesn't have in Settings.
- An emulator is listed as not supported yet: SaveHalla doesn't know where it keeps
  its saves. Ask for it in
  [Feature Requests](https://github.com/ThePrismSystem/savehalla/discussions/categories/feature-requests).

For anything else, [open a bug report](https://github.com/ThePrismSystem/savehalla/issues/new/choose).
The form asks for your SaveHalla version, device, root method and emulator.

## How it works

[docs/how-it-works.md](docs/how-it-works.md) covers the helper, how it starts, what it
can read and write, two-way sync, older versions, how SaveHalla tells which game a file
is, game uploads, and what it sends to RomM. [docs/emulators.md](docs/emulators.md)
lists the emulators and where each keeps its saves.

## Status

SaveHalla is in alpha. All three phases of the design are built: it backs up saves
and save states to RomM, brings newer ones back with two-way sync, restores older
versions, and can upload games RomM doesn't have. Expect bugs, and start in Back up
only mode, which leaves the saves on the device alone unless you restore one, until
you've seen it work with your emulators. The design is in
[docs/superpowers/specs/2026-12-22-savehalla-design.md](docs/superpowers/specs/2026-12-22-savehalla-design.md)
and the plans are in [docs/superpowers/plans/](docs/superpowers/plans/).

## Development

[CONTRIBUTING.md](CONTRIBUTING.md) covers pull requests and what each change needs in tests.

Most checks CI runs come from a script under `scripts/`, with one step per CI job. CodeQL,
fuzzing, the link check and the Gradle wrapper's check run as actions, in CI only. Before pushing, run each script with `all`, starting with
`scripts/check-base.sh all`, then `scripts/changelog.sh all`,
`scripts/check-shell.sh all` and `scripts/check-android.sh all`. The Android checks need JDK 17 and the Android SDK.

Every change a player would notice gets a line in [CHANGELOG.md](CHANGELOG.md) under
[Unreleased], in the [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) format.
CI fails a pull request that changes the app without one, unless it has the
`skip-changelog` label. Before tagging a release, move those lines under a heading for
the new version and its date: the release workflow publishes that section as the
release notes, and stops if it's missing.

`scripts/check-android.sh device` runs the instrumented tests on a google_apis
emulator, with the helper started as root. When the RomM test server is up
(`scripts/romm-test-server.sh up`), they include an end-to-end test: it goes through
setup, opens and closes a stand-in emulator, and checks that its save and save state
reached RomM.

Gradle checks every dependency it downloads against the checksums in
`android/gradle/verification-metadata.xml`. After changing a dependency, or when a build
stops with "Dependency verification failed", run `scripts/update-verification.sh` and
commit the file. It runs every Gradle step CI runs, including the integration tests, so
it needs Docker.

## Support

If SaveHalla is useful to you, you can support it on
[Ko-fi](https://ko-fi.com/theprismsystem). The Settings screen has the same link.

## Licenses

The code is under the [MIT License](LICENSE). The app includes:

- argosy-sigil 2.0.0, unmodified, under the Mozilla Public License 2.0. Its license
  and third-party notices are in
  [android/app/src/main/assets/licenses](android/app/src/main/assets/licenses).
- [Figtree](https://github.com/erikdkennedy/figtree), under the SIL Open Font
  License 1.1.
- [libsu](https://github.com/topjohnwu/libsu), under the Apache License 2.0.
- [ZXing](https://github.com/zxing/zxing), under the Apache License 2.0.
- [Apache Commons Compress](https://commons.apache.org/proper/commons-compress/) and the Commons
  Codec, IO and Lang libraries it uses, under the Apache License 2.0.
- [XZ for Java](https://tukaani.org/xz/java.html), under the BSD Zero Clause License.
- The Ko-fi icon from [Simple Icons](https://simpleicons.org), under CC0 1.0.
