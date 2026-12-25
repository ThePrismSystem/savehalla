---
# savehalla-1n1z
title: A memory card moved to shared storage is read through the helper
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:55Z
parent: savehalla-u6vv
---

Choose the access by where the card really is.

PR 2: Use all of what sigil reports. Found by: Silent failure review (silent:I7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I7: A memory card moved to shared storage is read through the wrong access

- `app/sigil/SigilSaveCollector.kt:79`, called from `core/sync/EmulatorSync.kt:624`
- `cardIds` gets the card's real path but picks access by the save root: `access(saveRoot)`. With the root under `Android/data` and `[MemoryCards] Directory`, `[Folders] MemoryCards` or `MemcardAPath` pointing at, say, `/storage/emulated/0/PS1/cards`, the helper is asked for a path outside its policy and refuses. `collect` routes by real path, so only the card listing is wrong.
- Effect: not silent. The whole emulator's sync should stop with "Couldn't read the memory card ... (IO)" and retry forever, though the card is readable. The core tests use a fake collector, and I found no device test with a root and card on different sides.
- Confirmed for the wrong routing and the helper's refusal; plausible that sigil reports it as IO.
- Fix: `access(cardPath.substringBeforeLast('/'))`, plus a test with a root and a card on different sides.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

cardIds picks its access by the card's own folder, so a card moved to shared storage is read without the helper. SharedCardDeviceTest reads a card outside the save root.
