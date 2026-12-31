---
# savehalla-9nxn
title: Copy saves between emulators of the same platform
status: completed
type: feature
priority: normal
created_at: 2026-12-31T19:39:52Z
updated_at: 2026-12-31T23:29:24Z
parent: savehalla-wfo5
---

If a player has two emulators for one platform, for example Eden and Peanuts Native, each can have its own save of a game. This feature copies a save from one emulator to the other, in the direction that the player chooses.

This needs a brainstorming round and an approved design before the work starts.

## Questions for the design

- Does the player copy one time, or can SaveHalla keep both emulators in sync?
- Which emulators can exchange saves? Sigil reads each save into a neutral unit, so a collect from one layout and a restore to another can be possible. Find out for which platforms this is safe. Save states cannot be copied between different emulators.
- Where does the player start this: on the game, or on the Emulators screen for all games?
- What occurs when both saves changed? The question about two saves can be the model.
- Does it work without RomM?
- How do profiles map, for example the Switch users of each emulator?
- Emulators that share one save folder already have the same save. Do not offer the copy for them.
- Make a safety copy before each write, and do not write while an emulator runs.

## Tasks

- [x] Brainstorm with the user
- [x] Write the design and get the user's approval
- [x] Build it

## Summary of Changes

- "Use in another emulator" on the Status screen copies a game's save to the emulators that can use it, one time.
- "Keep the saves the same", for one game or for all games, gives each new save to the others after an emulator closes.
- If the emulators have different saves, one screen asks which save to continue with.
- RomM keeps one save for these games, in Back up only and in two-way sync.
- A device test copies a save through each pair of formats in both directions.
