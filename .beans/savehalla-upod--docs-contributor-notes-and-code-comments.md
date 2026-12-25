---
# savehalla-upod
title: 'Docs: contributor notes and code comments'
status: completed
type: task
priority: low
tags:
    - pr-8
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:49:22Z
parent: savehalla-v9ew
---

Correct the development notes, PRODUCT.md and a misplaced comment.

PR 8: Docs, types and simplification. Found by: Comment and docs review (comments:S22, comments:S23, comments:S24).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Comment and docs review S22

- S22. `README.md:176-177` and `CONTRIBUTING.md:23` "Every check CI runs comes from a script": CodeQL, fuzzing, the link check and Gradle wrapper validation run as actions with no script (`.github/workflows/codeql.yml`, `fuzz.yml`, `links.yml`, `gradle-wrapper.yml`).

### Comment and docs review S23

- S23. `PRODUCT.md:88-89` "so Argosy on another device can use them": Back up only uses a device-named slot, not `autosave` (`Settings.kt:73-78`), and hakuX saves carry SaveHalla's own `hakux` tag (`core/xbox/XboxSaveUnit.kt:18-19`).

### Comment and docs review S24

- S24. `core/helper/HelperMessages.kt:249-254`: `@Serializable` sits above the KDoc of `EventType`, so the comment isn't attached to the enum.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The README and CONTRIBUTING name the four checks without a script. PRODUCT.md says when Argosy can use a save. The comment on EventType is attached to it.
