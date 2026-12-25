---
# savehalla-tjaw
title: Identical platforms() calls and three copies of the request body helpers
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B5).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B5: `RommClient.platforms()` and `RommGames.platforms()` are identical; request-body helpers are triplicated

- `core/romm/RommClient.kt:68-71` and `core/romm/RommGames.kt:20-23` make the same call.
- The `json(text)` helper and media-type constants exist in both clients:
  - `RommClient.kt:132`, `:149-150`
  - `RommGames.kt:101`, `:107-108`
- `FORBIDDEN`/`CONFLICT` exist in both `RommGames.kt:105-106` and `RommHttp.kt:151-152`.
- **Change:** put `platforms()`, `json(serializer, value)` and the media types on `RommHttp`, and make both clients delegate to it.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

RommHttp.kt holds JSON_TYPE, BINARY_TYPE, jsonBody(serializer, value) and RommHttp.platforms(), shared by both clients; FORBIDDEN and CONFLICT are public constants.
