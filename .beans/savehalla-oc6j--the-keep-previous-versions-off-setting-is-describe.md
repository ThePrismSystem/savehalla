---
# savehalla-oc6j
title: 'The Keep previous versions: Off setting is described two opposite ways'
status: completed
type: bug
priority: high
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:10:51Z
parent: savehalla-o9ym
blocked_by:
    - savehalla-hx5g
---

With Off, SaveHalla sends no cleanup, but the help text, PRODUCT.md and how-it-works say only the newest is kept. Fix the text or the code once RomM's behavior is known.

PR 7: Docs, comments and cleanup. Found by: Comments and docs review (comments 10).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Comments and docs review 10: "Keep previous versions: Off" described two opposite ways

- `core/settings/Settings.kt:17`: "null turns cleanup off".
- `core/romm/RommModels.kt:64`: "[keep] is … null to keep all".
- `android/app/src/main/res/values/strings.xml:126` (user-facing help for Off): "RomM keeps only the newest save of each game."
- `PRODUCT.md:80`: "a setting turns version keeping on and sets how far back to keep".
- `docs/how-it-works.md:78`: "up to the number 'Keep previous versions' allows". This is ambiguous for Off. Line 208-209 says, correctly, that only an On setting deletes versions.
- Code: with Off, `RommClient.uploadSave` sends `autocleanup=false` and no limit, so RomM deletes nothing. Off therefore keeps every version, and the Off help text and PRODUCT.md have it backwards. how-it-works:73-74 ("RomM keeps older versions") holds only on this reading. Confirm against RomM 5.5's `autocleanup` handling.
- Fix: set the Off help text to "RomM keeps every save of each game". PRODUCT.md: "a setting limits how many previous versions RomM keeps". how-it-works:78: "…up to the number 'Keep previous versions' allows, or all of them with it off."

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

RomM 5.5.2 prunes a slot only when an upload asks (autocleanup), else keeps up to MAX_SAVES_PER_SLOT (50). Off now reads No limit, with matching help, docs and comments; code unchanged.
