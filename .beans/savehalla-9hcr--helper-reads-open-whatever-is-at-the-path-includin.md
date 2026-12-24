---
# savehalla-9hcr
title: Helper reads open whatever is at the path, including a FIFO that blocks forever
status: todo
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T14:29:03Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: Core code review (code-core S2).

## Checklist

- [ ] Write a test that fails because of this
- [ ] Fix it and see the test pass
- [ ] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S2: Core code review

`core/helper/HelperRequestHandler.kt:106` and `:177`: `Read`/`ReadText` open whatever is there. A FIFO the emulator leaves in its folder blocks the helper's client thread forever, and `HelperSession.call` (`core/helper/HelperSession.kt:71`) has no timeout, so the sync worker hangs too. Require `Files.isRegularFile(path, NOFOLLOW_LINKS)`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.
