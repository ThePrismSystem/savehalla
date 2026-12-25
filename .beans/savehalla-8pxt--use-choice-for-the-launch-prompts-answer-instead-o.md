---
# savehalla-8pxt
title: Use Choice for the launch prompt's answer instead of Boolean?
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:07Z
updated_at: 2026-12-25T01:47:27Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Type design review (types S6).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Type design review S6: The launch prompt's answer is a tri-state `Boolean?`

- **Where:** `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/launch/LaunchPrompt.kt:56-87`, `LaunchPopup.kt:93-97`, `LaunchPopupContent.kt:68-69`
- `true` means use RomM, `false` means keep this device, `null` means no answer, and the meaning is mapped by hand in three files. `offer.games.zip(shown.games)` (`LaunchPrompt.kt:69`) relies on two parallel lists staying in step.
- **Change:** Reuse `Choice`. Carry `hereMs` on `LaunchOffer`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LaunchAnswer.act takes Choice? (KEEP_ROMM, KEEP_DEVICE, null), and the popup's keys and buttons answer with it; LaunchOffer.hereMs carries when the device's save changed, so act and leave no longer zip a parallel list. tell still finds a title by the offer's index in the popup's list, which ui() builds from the same offers.
