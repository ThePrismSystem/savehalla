---
# savehalla-kow7
title: The start file run as root can be changed by other apps
status: completed
type: bug
priority: high
tags:
    - pr-5
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:54:53Z
parent: savehalla-7zrk
---

Narrow the window and tell the player what remains.

PR 5: Root helper security. Found by: Comment and docs review, Root helper security review (helper:H1, comments:I9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Root helper security review H1: H1 (high) The start file that is run as root sits where other apps can change it

- Where: core/start/StartFile.kt:10-16; app/start/ScriptStarter.kt:24-33; UI text in strings.xml:155-156
- Attacker: another app with All files access (common among emulators and file managers) or legacy storage write access. Only for the "Run script as Root" starter.
- Path: SaveHalla writes Download/SaveHalla/start-savehalla.sh and tells the player to run it as root. The text is compared only when SaveHalla writes it, not when the menu runs it. An app that changes the file after that gets its own line run as root. The file also stays after the helper starts, so later manual starts are exposed too.
- Confidence: confirmed for apps with write access to shared storage. Plausible for an app with no permission that creates the file first: `writeText` rewrites an existing file rather than replacing it, so its creator may keep MediaStore ownership (not tested).
- Known trade-off: the design first ran a hash-checked copy from /data/local/tmp, then dropped it because that would not protect the Download file (spec line 237). docs/how-it-works.md says the file is rewritten when it differs, which does not cover a change made after the write.
- Fix: put the file in SaveHalla's own Android/data folder if the firmware's picker can open it (other apps are kept out on Android 11+). Otherwise: delete and recreate it rather than rewriting, watch it while waiting, delete it once the helper connects, and tell the player to run it right after SaveHalla writes it. Those only narrow the window.

### Comment and docs review I9: Rewriting the start file doesn't protect it, though the text reads as if it does

- Claim: `docs/how-it-works.md:135-136`; KDoc at `app/start/ScriptStarter.kt:11-15`.
- Code: the file is compared and rewritten only when SaveHalla tries to start the helper (`ScriptStarter.kt:24-33`). Between that and the player picking it, an app that can write to Download can replace it, and the firmware runs the result as root.
- Correction: state the remaining risk: "Another app with access to Download could still change the file before you pick it, and it runs as root."

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The start file is deleted and made anew each time, and deleted once the helper runs. The setup step and how-it-works say what risk remains and to pick it right away. Whether the firmware's picker can open Android/data isn't known, so the file stays in Download.
