# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack

- Kotlin with Jetpack Compose, plus libsu for root access. (The maintainer chose this.
  It matches muninn and the RomM apps, and can reuse the maintainer's own save sync code
  from the RomM kit under MIT.)
- Public GitHub repository under the MIT licence, held to the same checks as muninn:
  detekt, ktlint and Android lint with warnings as errors, Kover at 80% per test job,
  Codecov at 90% of changed lines, gitleaks, zizmor, actionlint, typos, markdownlint,
  Conventional Commits, CodeQL, Scorecard, Renovate with a 7-day wait, and a signed
  release workflow with a published certificate hash.

## Users

The primary user owns a rooted Android handheld (the maintainer's is an AYN Thor) and
plays with the regular emulators, the ones that use a game library on the device, not
RomM's streaming versions. They also run a RomM server. They want their saves in RomM
so they can carry on playing on another device and so they have a backup if the
handheld is lost or reset.

## Product Purpose

The app keeps the in-game saves and save states of every supported emulator on the
device in sync with RomM, without the player copying files by hand. Success is never
thinking about saves: closing a game puts its save in RomM, and picking up the handheld
after playing elsewhere offers the newer save before the game loads it.

## Positioning

Argosy, RomM's own launcher, already syncs saves, but only for games launched from
Argosy and only for saves it can reach without root ("Save folder access blocked" for
emulators such as Dolphin, which keep saves under Android/data). This app works with
any launcher, reaches private save folders through root, and matches local games to
RomM by hash and game ID, not only by file name.

## Operating Context

- Runs in the background on the handheld. The player opens it to set it up, to check
  what synced, and to answer the occasional question.
- The Thor has a 6-inch 1080p top screen and a 3.92-inch bottom screen and is held like
  a controller, so the app must work with a gamepad as well as touch. On the Thor the
  bottom screen is available for extras; other devices have one screen.
- Popups appear over a launcher or an emulator that is starting, so they must be quick
  to read and answer with face buttons.
- The maintainer launches games from Cocoon, a launcher.

## Capabilities and Constraints

- Needs root, from any of three sources: `su` on a rooted device, the AYN Thor
  firmware's root service (`PServerBinder`) on a stock Thor, or the firmware's "Run
  script as Root" menu on other handhelds (Retroid, for example). Android 11 or later.
- Syncs in-game saves and save states. Save states carry the emulator name and version,
  since they only load in the same emulator and often only in the same version.
- Uploads as soon as an emulator closes.
- A permanent notification shows sync status by default. A setting switches to "only
  when needed": silent unless the app needs an answer or something failed.
- The status screen (what synced, what's waiting, what needs an answer) is the screen
  that matters most.
- Two modes, chosen by the player: backup only (upload) or two-way sync (upload and
  pull). In two-way sync, when both the device and RomM changed since the last sync,
  the player chooses which to keep.
- Launch check (two-way only): when an emulator starts, the helper pauses it before it
  loads a save, and the app checks RomM. If RomM has a newer save, a popup asks whether
  to pull it. Without an answer in 45 seconds the emulator goes on with the device's
  save, and the choice waits on the Status screen.
- Saves are uploaded as raw files. Emulators that keep a save as a folder (Switch, Wii,
  PSP, Vita, PS3) upload it as a zip, since RomM stores one file per save.
- Emulators covered: whichever are installed, starting from muninn's catalog of 31,
  including DuckStation and ARMSX1. Each emulator is described by one data file.
- Matching a local game to RomM: by the player's earlier answer first, then hash, then
  game ID, then title in the same region. When more than one RomM game fits, the app
  asks. Another region counts as another
  game, because its saves usually do not work.
- Previous versions: a setting limits how many versions RomM keeps, or leaves that to RomM's own
  limit.
- The Games screen lists only games with a save on the device or in RomM.
- Optional setting, off by default: upload games with saves that RomM does not have, so the
  saves have somewhere to go.
- Shared memory cards (PS2, and Dolphin or PS1 when set up that way) are split per game
  for upload and written back into the card on pull.
- A save that two-way sync replaces is kept in a local folder for 30 days.
- Saves are stored in RomM the same way Argosy stores them. With two-way sync on, they go in
  the slot Argosy uses, so Argosy on another device can use them. Back up only uses a slot of
  the device's own, and hakuX saves have a tag of SaveHalla's own; Argosy doesn't look for either.
- Terms: "RomM" is the player's self-hosted game library server. "Regular emulator"
  means the normal app, not the RomM streaming fork. "Save" is the in-game save;
  "state" is a save state.
- Name: SaveHalla (chosen for now).

## Brand Commitments

The name is SaveHalla. The mark is two memory cards: this device's copy in front,
filled console blue (#5C7CFF) with two slots, and RomM's copy behind it as a #8FA4FF
outline, on the Ground navy (#0A0C24). The wordmark sets "Save" in Figtree Light and
"Halla" in Figtree SemiBold in #8FA4FF, with "Emulator saves, synced with RomM" under it.
The launcher icon layers are in `android/app/src/main/res/drawable/`, and the README's
icon and logo are `docs/images/icon.svg` and `docs/images/logo.svg`.

## Evidence on Hand

The README's screenshots in `docs/screenshots/` show sample games, not real use. No
users or numbers exist yet; future work must not invent them.

## Product Principles

- A save is never lost: any save the app replaces can be brought back. A save state can be too,
  except one in RomM that the player chose to replace with the device's.
- Ask only when the app can't know: matching, conflicts and newer saves at launch are
  the only questions.
- Stay out of the way of playing: popups answer with one button press.
- Work with any launcher and any supported emulator, not one blessed path.

## Accessibility & Inclusion

Every screen and popup works with a gamepad, a d-pad and face buttons, as well as touch.
