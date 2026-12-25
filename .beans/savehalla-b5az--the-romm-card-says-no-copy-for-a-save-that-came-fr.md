---
# savehalla-b5az
title: The RomM card says No copy for a save that came from RomM
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Use the later of the upload and pull times.

PR 3: Say what isn't backed up. Found by: Comment and docs review (comments:I12).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Comment and docs review I12: After a download, the RomM card can say "No copy"

- Claim: `strings.xml:41`, shown by `app/ui/status/FocusPanel.kt:63-68`.
- Code: `rommAtMs = record?.uploadedAtMs` (`app/ui/status/StatusViewModel.kt:153`). A save that only ever came down from RomM has no upload time, so the RomM card says "No copy" for a save that came from RomM. For others it shows the last upload, not the newer copy.
- Correction: use the later of `uploadedAtMs` and `pulledAtMs`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The RomM card uses the later of the last upload and download (GameRecord.inRommAtMs).
