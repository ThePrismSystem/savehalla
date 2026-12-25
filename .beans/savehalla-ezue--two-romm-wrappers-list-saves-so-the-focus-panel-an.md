---
# savehalla-ezue
title: Two RomM wrappers list saves, so the focus panel and Versions can disagree
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:17:09Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B4).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B4: Two RomM wrappers for `GET /api/saves`; the focus panel and the Versions screen can disagree

- `core/romm/RommClient.kt:119-130` (`saves(romId, slot)`, sends `rom_id`) is used only by `app/ui/status/StatusViewModel.kt:173` to count versions.
- The Versions screen lists through `Versions.list` → `RommSaveSync.saves` (sends `rom_ids` and filters by `romId`).
- **Change:** count with `Versions.list(client.sync, romId, slot).size` and delete `RommClient.saves`. Its tests move to `client.sync.saves`: `RommIntegrationTest.kt:126,137,138` and `RommClientTest.kt:248`.
- **Why:** "N versions" on the focus panel and the list on the Versions screen should come from one query.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The focus panel already counted through Versions.list (earlier PR). RommClient.saves is gone: upload recovery and the tests list through client.sync.saves.
