# SaveHalla

[![codecov](https://codecov.io/gh/ThePrismSystem/savehalla/graph/badge.svg?token=EJ2WKY4553)](https://codecov.io/gh/ThePrismSystem/savehalla)

SaveHalla uploads the saves and save states of your Android emulators to
[RomM](https://github.com/rommapp/romm) when you close a game, so you have a backup
and can pick the game up on another device. It works from outside the emulators: you
launch games the way you do now, from the emulator or from any launcher.

Many emulators keep their saves under `Android/data` or in their private folder,
where other apps can't read them. SaveHalla reads them with root, through a small
helper process that takes requests from SaveHalla only.

## Status

SaveHalla is being built and has no release yet. The first version backs up saves
and save states to RomM. Bringing a newer save from RomM back to the device comes
after that. The design is in
[docs/superpowers/specs/2026-12-22-savehalla-design.md](docs/superpowers/specs/2026-12-22-savehalla-design.md)
and the plans are in [docs/superpowers/plans/](docs/superpowers/plans/).

## What it needs

- Android 11 or later with root: Magisk, KernelSU or APatch, or the root service in
  the AYN Thor's firmware.
- A RomM server, version 5.5 or later.

## Development

Every check CI runs comes from a script under `scripts/`, and each CI job runs one
step of one script. Before pushing, run each script with `all`, starting with
`scripts/check-base.sh all`, then `scripts/check-shell.sh all` and
`scripts/check-android.sh all`. The Android checks need JDK 17 and the Android SDK.

## Licenses

The code is under the [MIT License](LICENSE).
