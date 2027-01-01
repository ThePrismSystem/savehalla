# Saves between emulators: design

Bean: `savehalla-9nxn`. Mockups: "SaveHalla saves between emulators" (approved 2026-12-31).

## Why

Players try a game in another emulator when it runs badly in the first one, or when one of them gets an update. Their progress must come with them. Now each emulator has its own save, and the player has to move files by hand.

## What the player gets

1. **Use in another emulator**, a button on each game that another turned-on emulator can play with the same save. It opens a page in the game's panel (on the Thor, the bottom screen). The player selects emulators and copies the save one time. R1 opens the page.
2. **Keep the saves the same**, a switch on that page. SaveHalla then gives a new save of this game to all its emulators each time one of them closes.
3. **Same save in all emulators**, a switch on the Emulators screen that does this for all games. One game can still be turned off on its page.

Both work in Back up only and in Two-way sync. All switches are off at first.

## Goals and limits

- No save is lost. SaveHalla keeps a safety copy before each write, and writes nothing while an emulator runs.
- Only pairs that a test has copied in both directions are offered. Save states are never copied.
- Only emulators that are turned on in SaveHalla take part, because the others have no access to their folders.
- A game must be in RomM, as for all of SaveHalla's work on saves.
- RetroArch takes part in a game when SaveHalla knows the core that plays it.
- Emulators that use the same save file already share it, and are not offered.
- Deleting a save in one emulator does not delete it in the others.

## Approaches

- **Copy on the device (chosen by the user).** Collect the save from one emulator with sigil, then restore it to the other one. It works offline and in both modes, and uses the code that restores older saves.
- **Send it through RomM.** This needs a connection, and Back up only does not write to the device.

## How it works

**Pairs.** `SaveFamilies` lists, for each console, the sigil layouts whose saves can be exchanged. Two emulators with one layout are always a pair. The first list is PlayStation (DuckStation, ARMSX1, and SwanStation, Beetle PSX, Beetle PSX HW and PCSX ReARMed in RetroArch), PSP (PPSSPP, RetroArch), DS (WatermelonDS, and melonDS, melonDS DS and DeSmuME in RetroArch), PS3 (aPS3e, ARMSX3) and Switch (Eden forks, the Peanuts format). A device test copies a save through each pair in both directions with the real sigil, and a pair that fails leaves the list.

**A copy.** SaveHalla takes the locks of all emulators concerned. It opens a helper session for the source, collects its save to a private file, and closes the session. Then it opens one for each target and restores the file there. Thus no session reaches two emulators' folders. The target's record says that the save was put there, so its next sync uploads it. If RomM has the save already and the two emulators have one save in RomM, the target's record takes over that of the source, and nothing is uploaded.

**Games kept the same.** For each game, SaveHalla remembers the hash and the files of each emulator's save when they were last the same. After an emulator closes, it compares:

| What changed since then | What SaveHalla does |
|---|---|
| Nothing | Gives the save to an emulator that has none |
| One emulator's save, or several to the same save | Copies it to the others |
| Several, to different saves | Asks which one to keep |
| Never the same before | Copies if there is one save, else asks |

An emulator that is open gets the save after it closes. This work does not need a network. With one, it runs after the sync of the emulator that closed, so that RomM gets the save one time.

**RomM.** RomM gets one save for a game that is kept the same:

- In Two-way sync, the newest save of any layout in the family counts as RomM's save of that game. An emulator whose save equals it uploads nothing.
- In Back up only, an emulator does not upload a save that another one of this device already sent to the same slot.
- When a player turns the switch off, each emulator goes back to its own saves in RomM. The save on the device then goes up as the newest of that emulator.
- "Older saves" lists the saves of all layouts in the family for such a game, and any of them can be restored.

**The question.** One screen lists all games whose saves are different, with the time of each save. The save that changed last is selected. The chosen save goes to RomM as the newest. "Use these saves" copies them. "Decide later" leaves all saves as they are, and the Status screen keeps the question.

## Left to the builder

Names, the split into files, and the wording of errors. A failed copy leaves the target's save as it was, and the page shows why.

## Tests

- Unit tests for each line of the table, for an open emulator, for a copy that stops partway, and for the RomM rules above.
- Device tests for each pair with the real sigil, for the page and the question at both screen sizes, and for the R1 button.
