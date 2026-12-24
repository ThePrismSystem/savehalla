---
# savehalla-vjhf
title: A failed setLastModified is ignored
status: todo
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T14:29:03Z
parent: savehalla-i33f
---

Xbox games list saves by file time, so a pulled save can show the wrong date.

PR 2: Security and the root helper. Found by: Silent failure review (silent-failures M5).

## Checklist

- [ ] Write a test that fails because of this
- [ ] Fix it and see the test pass
- [ ] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M5: Silent failure review

`core/helper/HelperFileWriter.kt:49`: the result of `setLastModified` is ignored. Xbox units that carry file times can be restored with the wrong times.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.
