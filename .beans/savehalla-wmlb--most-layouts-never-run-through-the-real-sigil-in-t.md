---
# savehalla-wmlb
title: Most layouts never run through the real sigil in tests
status: completed
type: task
priority: high
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:56Z
parent: savehalla-u6vv
---

A device test per layout that collects, changes, restores and compares, with input shaped as in production.

PR 2: Use all of what sigil reports. Found by: Test coverage review (tests:T2, tests:T12).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review T2: Most layouts never run through real sigil, and restore is tested for two (gap)

`appDevice/sigil/SigilLayoutsDeviceTest.kt`, `SigilAdapterDeviceTest.kt`, `SharedCardDeviceTest.kt`
- Never collected or restored by real sigil in any repo test: `duckstation`, `pcsx2_standalone`, `azahar`, `eden`, `ppsspp_standalone`, `armsx1`. RetroArch cores for Sega CD, PlayStation, PSP, Saturn and Dreamcast are also absent.
- Restored by real sigil: only `dolphin_standalone` and `peanuts`. hakuX's restore is SaveHalla's own and is tested.
- Every sigil adapter test passes `emptyList()` as the listing, which the adapter turns into `null` (`app/sigil/SigilSaveCollector.kt:45`). Production passes the real listing. Only the end-to-end tests do that, for a single GCI.
- `Sigil.layoutSubdirs` decides which folders a sync walks (`core/sync/EmulatorSync.kt:293`), and no test checks it against a shipped definition. The core fixture hardcodes its own answers.
Bug that could slip through: a wrong option name or value (`Card1Type`, `Slot1_Filename`), or a subfolder sigil names differently, collects the wrong card or finds no saves, with all tests green.
Tests to add: a device test per layout with production-shaped input (real listing, options read from the fixture) that collects, changes, restores and compares bytes, with a second game on shared cards. Also one looping over `DefinitionLoader.loadAll()` that checks `layoutSubdirs` against each definition's save folders.

### Test coverage review T12: DuckStation's first pull with no card yet is untested (gap)

`core/sync/EmulatorSync.kt:498`, `core/backup/CardTitles.kt`
With no card holding the game's ID, the content path stays the ROM file's name ("Final Fantasy VII (Disc 1)"), while DuckStation names cards by title ("Final Fantasy VII"). A pull could write a card DuckStation never opens and report success. What sigil names the file was not checked.
Add: a two-way sync with an empty `memcards` folder and a RomM save, plus a real-sigil restore checking the file name.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SigilRoundTripDeviceTest collects, changes and restores a save in each layout the finding names, with the files a sync lists and a second game on shared cards. It also checks every definition's save folders. A first DuckStation card is named after the game's title, or the pull asks the player to save once first.
