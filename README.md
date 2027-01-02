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

SaveHalla uploads the saves of your Android emulators to [RomM](https://github.com/rommapp/romm)
when you close a game. For some emulators, it also uploads the save states. Thus you have a backup,
and you can continue the game on a different device. You start games the same way as before, from
the emulator or from a launcher. With two-way sync on, SaveHalla also copies newer saves from RomM
to the device, and asks you first when you start a game.

Many emulators keep their saves in `Android/data` or in their private folder, and other apps cannot
read those folders. SaveHalla reads them with root, through a small helper process that accepts
requests only from SaveHalla. In Back up only mode, SaveHalla changes a save on the device only when
you restore an older one, or use a save in another emulator. In two-way sync, it writes the saves from
RomM to the device. Before each
write, it makes a backup of the files that it replaces. You can restore this backup under Older
saves. SaveHalla deletes these backups after 30 days, unless you set it to keep them. They are also
gone if you uninstall SaveHalla, clear its data or reset the device. To prevent this, choose a folder
of your own for the settings and these backups.

> [!WARNING]
> Keep your own copy of each save that you cannot lose. SaveHalla needs root, and its helper runs as
> root to read your emulators' save files. In two-way sync, the helper also writes these files. You
> use SaveHalla at your own risk, and it has no warranty.
>
> RomM keeps only one copy of each save state. The newest upload replaces it, also in Back up only and
> also from a different device. For saves, RomM keeps older ones.
>
> Download SaveHalla only from the
> [Releases](https://github.com/ThePrismSystem/savehalla/releases) page of this repository.
> SaveHalla is an unofficial project. AYN, RomM and the developers of the supported emulators do not
> endorse it and have no affiliation with it. Their names and trademarks belong to their owners.

## Screenshots

The screenshots show sample games. The screen has the same size as the top screen of the AYN Thor.

| Status | A game that is not backed up |
|---|---|
| ![Status screen. It lists the games by console, and shows for the selected game when its saves on the device and in RomM were made](docs/screenshots/status.png) | ![Status screen with the filter Not backed up. The details tell why the save of the selected game stays on the device](docs/screenshots/not-backed-up.png) |
| Emulators | Settings |
| ![Emulators screen. It lists the version, game count and save folder of each emulator, with a switch for its backup](docs/screenshots/emulators.png) | ![Settings screen with the sync mode, notification, older saves to keep, game folders and the helper's status](docs/screenshots/settings.png) |
| Two different saves | Older saves |
| ![Question about a save that changed on the device and in RomM. It asks which save to keep](docs/screenshots/conflict.png) | ![Status screen with the older saves of a game beside the list. Each has its date, the device it came from and a Restore button](docs/screenshots/versions.png) |

## What it needs

- Android 11 or later.
- Root. The next table shows what to do for your device.
- A RomM server, version 5.5 or later. If its address starts with `https://`, it needs a certificate
  that Android trusts, for example from Let's Encrypt. If you have your own certificate authority,
  first install its certificate on the device.
- Your games in RomM, and the game files on the device. SaveHalla backs up a save only if it finds the
  game of the save in RomM. It can upload the missing games if you turn this on in Settings.

| Root | What to do |
|---|---|
| AYN Thor | Nothing. SaveHalla uses the root service of the firmware, so you do not have to root the device. |
| Magisk | Allow SaveHalla when Magisk asks. Magisk 31.1 and later do not ask: open Magisk, go to Superuser and turn on SaveHalla. |
| KernelSU, APatch | Open the manager app and give SaveHalla superuser access. |
| A firmware with a Run script as Root menu | When SaveHalla tells you, choose `Download/SaveHalla/start-savehalla.sh` in that menu immediately. Do this again after each update of SaveHalla. |

## Supported emulators

An asterisk (*) means that there is no record of a test with a real save on a device. Make your own copy
of the saves before you use two-way sync with these emulators.

| Emulator | Systems | Save states |
|---|---|---|
| Dolphin, including DolphinCS | GameCube, Wii | Yes |
| Eden, including Eden Duo | Switch | No |
| Citron Neo | Switch | No |
| Lemon | Switch | No |
| Azahar, including Azahar RF | 3DS | Yes |
| 3comp | 3DS | No |
| Pocket Native | 3DS | No |
| ctrnative | 3DS | No |
| WiiDS* | Wii and GameCube: nine games. [docs/emulators.md](docs/emulators.md#wiids) names them | No |
| PokeDaisy | Game Boy, Game Boy Color, Game Boy Advance, Nintendo DS, 3DS, GameCube* | No |
| Citra MMJ | 3DS | No |
| DuckStation | PlayStation | Yes |
| ARMSX1 | PlayStation | No |
| NetherSX2, including NetherSX2-Turnip | PlayStation 2 | Yes |
| ARMSX2 | PlayStation 2 | Yes |
| Play!* | PlayStation 2 | Yes |
| EmuCoreX* | PlayStation 2 | Yes |
| PPSSPP, including PPSSPP Duo | PSP | Yes |
| Vita3K*, including Vita3K+ | PS Vita | No |
| Vita Native* | PS Vita | No |
| aPS3e* | PS3 | No |
| RPCSX | PS3 | No |
| ARMSX3 | PS3 | No |
| Cemu | Wii U | No |
| Fractal* | Wii U | No |
| hakuX*, including Xbox-Mali | Xbox | No |
| X1 BOX* | Xbox | No |
| XenDroid | Xbox 360 | No |
| X360 Mobile | Xbox 360 | No |
| Peanuts Native, including Valhall Native | Switch | No |
| Asterwake | Switch 2, Switch | No |
| Banana Native | Switch 2, Switch | No |
| Alpine | Switch 2, Switch | No |
| WatermelonDS | Nintendo DS | Yes |
| melonDS | Nintendo DS | Yes |
| SeedlessDS | Nintendo DS | Yes |
| Flycast* | Dreamcast | Yes |
| Gopher64 | Nintendo 64 | Yes |
| Joey64 | Nintendo 64 | Yes |
| PICO-8* | PICO-8 | No |
| ScummVM* | ScummVM | No |
| Lemuroid | Game Boy, Game Boy Color, Game Boy Advance, Nintendo 64, Nintendo DS, Mega Drive, Master System, Game Gear, Sega CD, PlayStation | Yes, but not for Nintendo DS |
| RetroArch | Game Boy, Game Boy Color, Game Boy Advance, Nintendo 64, Nintendo DS, Mega Drive, 32X, Master System, Game Gear, Sega CD, PlayStation, PSP, Saturn, Dreamcast | Yes |

In RetroArch, SaveHalla does not back up the saves of other systems, such as SNES, NES, PC Engine, Neo
Geo Pocket, WonderSwan and Lynx.

SaveHalla cannot read the game ID in `.gcz`, `.pbp` and `.ecm` files. Emulators that name a save after
the ID of the game need it, so convert these files to a different format, such as `.rvz` or `.chd`.

[docs/emulators.md](docs/emulators.md) gives the packages of each emulator, and the folders of its
saves and save states. It also gives limits, such as shared Dreamcast, Sega CD and Saturn memory cards
in RetroArch. SaveHalla's catalog also contains emulators that it does not support yet. If
you installed one of these, the Emulators screen shows it as not supported yet.

## Install

Download `savehalla-<version>.apk` from the
[Releases page](https://github.com/ThePrismSystem/savehalla/releases) and install it.

In 2027, Android can start to refuse apps from developers that Google did not verify. If it refuses
SaveHalla, Google's page on
[developer verification](https://developer.android.com/developer-verification) explains what you can do.

Each release also has the SHA-256 of the APK. To check it, run
`sha256sum -c savehalla-<version>.apk.sha256`. All releases are signed with the same certificate. The
SHA-256 of the certificate is:

```text
e358c2ebd313db3a20d23e8dea112aaf20d5ac2a2726ea55fcc222a48109727c
```

To see the certificate of an APK, run `apksigner verify --print-certs savehalla-<version>.apk`. Apps
such as AppVerifier can also check it.

Each release also has a Sigstore signature, `savehalla-<version>.apk.sigstore.json`. The release
workflow of this repository makes the signature. To check that the APK came from this workflow and from
a version tag, use [cosign](https://github.com/sigstore/cosign):

```sh
cosign verify-blob savehalla-<version>.apk \
  --bundle savehalla-<version>.apk.sigstore.json \
  --certificate-identity-regexp '^https://github\.com/ThePrismSystem/savehalla/\.github/workflows/(release\.yml@refs/tags/v.+|sign-release\.yml@refs/heads/main)$' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com
```

Releases after 0.1.0-alpha.3 also have SLSA provenance, `savehalla-<version>.apk.intoto.jsonl`. This
is a signed record of the workflow, commit and tag that built the APK. To check it, use
[slsa-verifier](https://github.com/slsa-framework/slsa-verifier):

```sh
slsa-verifier verify-artifact savehalla-<version>.apk \
  --provenance-path savehalla-<version>.apk.intoto.jsonl \
  --source-uri github.com/ThePrismSystem/savehalla \
  --source-tag v<version>
```

From version 0.1.0-alpha.13, SaveHalla can update itself. In Settings, select "Check now", or turn on
Automatic updates. [Updates](docs/how-it-works.md#updates) tells what SaveHalla checks before it
installs a version.

[Obtainium](https://obtainium.imranr.dev/) can also install SaveHalla and keep it up to date:

1. Add `https://github.com/ThePrismSystem/savehalla` as an app in Obtainium.
2. Turn on Include prereleases, because all versions are prereleases at this time.

After you install SaveHalla, open it and do the setup:

1. Keep SaveHalla's settings and save backups private, or choose a folder of your own for them. If you
   used SaveHalla on the device before, choose the same folder to restore them.
2. Type your RomM address. This is the only text that you type on the device. SaveHalla shows a link
   and a QR code for RomM's approval page. If the address starts with `http://`, the connection has no
   encryption. Other people on the network can then read your sign-in and your saves.
3. On a phone or computer that is signed in to RomM, open the link or scan the QR code.
4. Approve SaveHalla on that page.
5. Start the root helper with the root method that your device has. [What it needs](#what-it-needs) tells
   what to do for each one.
6. Allow access to all files, so that SaveHalla can read your games.
7. Add the folders that contain your games. SaveHalla opens the game files that it needs to find the
   game of each save.
8. Turn on the emulators that you want to back up.
9. Choose Back up only or Two-way sync. Back up only is the default and the best choice to start with. You
   can change this later in Settings.
10. Start the backup. SaveHalla shows what it does for each emulator. The first sync can take several
    minutes, and it goes on if you leave the screen.
11. Answer the questions, if SaveHalla has any.

Android also asks if SaveHalla can show notifications. It asks for permission to install apps when you
first update SaveHalla in the app. In two-way sync, the helper lets SaveHalla show its question on top of
an emulator.

After the setup, SaveHalla uploads the changed saves each time that you close a game. It also uploads
the save states of the emulators with Yes in the table above. The Status screen shows each game's copy
on the device next to its copy in RomM.

To continue a game in another emulator, select the game and choose "Use in another emulator". SaveHalla can
also keep the save the same in all your emulators that can use it.

In two-way sync, SaveHalla copies newer saves from RomM after you close a game and at a check every 6
hours. It asks you only if the save on the device also changed. When you start a game, it asks you
before it copies a newer save. It does not sync deletions: if you delete a save on the device, two-way
sync copies it from RomM again.

To stop SaveHalla, uninstall it. The helper stops in about one minute. Your saves stay in the emulators
and in RomM.

## If something goes wrong

- The notification or the Status screen tells you that the helper stopped. SaveHalla does not upload
  saves until the helper runs again. Open SaveHalla and press Start root helper on the Status screen.
- Uploads wait for RomM. SaveHalla keeps the uploads and sends them when it can connect to RomM. Open
  RomM in a browser on the same device. If RomM opens there, make sure that no VPN or firewall app
  blocks SaveHalla.
- RomM did not accept the sign-in of the device. Open SaveHalla and sign in again. The saves that are
  already in RomM stay there.
- The row of a game says "Not in RomM". Its saves stay on the device until the game is in RomM. Add the
  game to RomM, or turn on Upload games RomM doesn't have in Settings.
- An emulator shows as not supported yet. SaveHalla does not know where this emulator keeps its saves.
  Ask for the emulator in
  [Feature Requests](https://github.com/ThePrismSystem/savehalla/discussions/categories/feature-requests).

For other problems, [open a bug report](https://github.com/ThePrismSystem/savehalla/issues/new/choose).
The form asks for your SaveHalla version, device, root method and emulator, and tells how to get a log.

## How it works

[docs/how-it-works.md](docs/how-it-works.md) explains these subjects:

- the helper, how it starts, and what it can read and write
- two-way sync and older saves
- how SaveHalla finds the game of a file
- game uploads
- the data that SaveHalla sends to RomM

[docs/emulators.md](docs/emulators.md) lists the emulators and the folders where they keep their
saves.

## Privacy

SaveHalla connects only to your RomM server, and to GitHub for its updates. It has no ads, analytics or
account of its own. You approve the device in RomM, so SaveHalla never gets your RomM password. It encrypts
its RomM token on the device.
[What SaveHalla sends to RomM](docs/how-it-works.md#what-savehalla-sends-to-romm) lists the data.

## Status

SaveHalla is a beta version, and it can have bugs.
SaveHalla backs up saves and save states to RomM, and copies newer ones to the device with two-way
sync. It restores older saves, and it can upload games that RomM does not have.

Start in Back up only mode. This mode does not change the saves on the device unless you restore one or
use one in another emulator, one time or each time it changes.
Use it until you know that SaveHalla works correctly with your emulators.

## Development

[CONTRIBUTING.md](CONTRIBUTING.md) explains pull requests and the tests that each change needs.

The Android checks need JDK 17 and the Android SDK. The other checks need these tools: gitleaks, zizmor,
actionlint, typos, markdownlint-cli2, shellcheck, shfmt and bats. The versions that CI uses are in
[lint.yml](.github/workflows/lint.yml), [shell.yml](.github/workflows/shell.yml) and
[requirements-ci.txt](.github/requirements-ci.txt).

Before you push, run these scripts in this order:

1. `scripts/check-base.sh all`
2. `scripts/changelog.sh all`
3. `scripts/check-shell.sh all`
4. `scripts/check-android.sh all`

Most of the checks in CI use these scripts, with one step of a script for each CI job. CodeQL, the
fuzz tests, the link check and the Gradle wrapper check are actions, and run only in CI.

If a player can notice a change, add a line for it to [CHANGELOG.md](CHANGELOG.md) below [Unreleased].
Use the [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) format. CI refuses a pull request
that changes the app without such a line, unless the pull request has the `skip-changelog` label.

Before you tag a release, move those lines below a heading with the new version and its date. The
release workflow publishes that section as the release notes. If the section is missing, the workflow
stops.

`scripts/check-android.sh all` does not run the integration tests and the instrumented tests.
`scripts/check-android.sh integration` runs the RomM client against RomM 5.5.2 in Docker.

`scripts/check-android.sh device` runs the instrumented tests on a google_apis emulator, with the
helper started as root. To include an end-to-end test, first start the RomM test server with
`scripts/romm-test-server.sh up`. This test does the setup, then opens and closes a small test
emulator. Then it checks that the save and the save state are in RomM.

`scripts/device-test.sh weekly` also needs the RomM test server. It runs the tests of a paused emulator, and
backs up a save with the minified release build. CI does this one time each week on Android 15. You can also
start the `device-weekly` workflow by hand, for example before a release.

Gradle checks each dependency that it downloads against the checksums in
`android/gradle/verification-metadata.xml`. Do these steps after you change a dependency, or when a
build stops with "Dependency verification failed":

1. Make sure that Docker runs. The script runs all Gradle steps of CI, which include the integration
   tests.
2. Run `scripts/update-verification.sh`.
3. Commit the changed file.
