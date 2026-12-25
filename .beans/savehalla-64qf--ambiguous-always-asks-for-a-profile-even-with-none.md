---
# savehalla-64qf
title: AMBIGUOUS always asks for a profile, even with none to pick
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:55Z
parent: savehalla-u6vv
---

Replace refusal strings with types: pick a profile, several files, uncollected, I/O, other. Only the first asks.

PR 2: Use all of what sigil reports. Found by: Silent failure review, Type design review (types:T3, silent:I9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T3: Refusals are strings, so AMBIGUOUS is mishandled in both directions

- `C/backup/SaveCollector.kt:97-101`, `C/backup/BackupRunner.kt:347-348`, `C/backup/BackupRunner.kt:127` (`NeedsProfile(profiles: List<String>)`), `C/sync/SaveRestorer.kt:31-34`, `A/sigil/SigilSaveRestorer.kt:46`
- Collect: sigil also returns AMBIGUOUS for two raw Dolphin cards with no MemoryCardSize, and for two emulator folders. Then `profiles` is empty, yet the runner builds `NeedsProfile(emptyList())`. That stops the emulator's whole run, states included, and asks the player to pick a profile. The picker only appears for more than one profile (`C/emulators/InstalledEmulators.kt:55-58`), so there is nothing to pick and it repeats every run.
- Restore: with two profiles and no local save to collect, sigil's restore answers AMBIGUOUS with the profiles (tested in `S/tests/integration_sync_profiles.c`). The adapter drops them and the game fails with a raw "AMBIGUOUS: ..." error; the player is never asked.
- Fix: a sealed refusal type mapped once in SigilCodes: `PickProfile(profiles)` requiring at least two, `AmbiguousFiles(problem)`, `Uncollected`, `Io(state)`, `Other(code, problem)`. Use it for both results and add a NeedsProfile pull outcome.

### Silent failure review I9: A profile question that returns after the player answered is never shown

- `core/status/StatusModel.kt:79-80`, `app/work/SyncEmulatorWorker.kt:158-164`, `core/backup/BackupRunner.kt:348`
- NeedsProfile stops the emulator's whole run. The headline counts it only while `settings.profiles` has no entry, and the notification goes out only the first time. If sigil answers AMBIGUOUS although a profile is chosen, as after that profile is deleted in the emulator, every run stops with nothing shown.
- Confirmed that it would be silent; plausible that sigil 2.0.0 answers AMBIGUOUS for a stale profile.
- Fix: count the question when the chosen profile isn't among `profileChoices`, and notify again when the choices change.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Refusal is a sealed type mapped once from sigil's error. Only PickProfile, with two or more profiles, asks the player; a pull can ask too. The question counts again when the chosen profile is gone.
