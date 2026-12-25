---
# savehalla-xxxz
title: Remove dead code and test-only hooks, and declare the log tag once
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:07Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify C6, simplify C7, simplify C8, simplify C9, simplify C10, simplify C11).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review C6: Simplification review

**Unused imports:** `import …core.helper.Running` is unused in `app/work/SyncEmulatorWorker.kt:22` and `app/ui/versions/VersionsViewModel.kt:7`. ktlint likely misses them because `LaunchResult.Running` uses the same simple name.

### Simplification review C7: Simplification review

**Unused colour:** `app/ui/theme/Tokens.kt:15` (`FocusSlot`) has no reference anywhere.

### Simplification review C8: Simplification review

**Test-only alias:** `core/helper/HelperRequestHandler.kt:135` (`MAX_WALK_ENTRIES`) is an alias of `FolderWalk.MAX_ENTRIES` used only by `HelperRequestHandlerTest:126,129`. Reference `FolderWalk.MAX_ENTRIES` there and drop the alias.

### Simplification review C9: Simplification review

**Test-only hook:** `core/helper/HelperRequestHandler.kt:13,72` (`onStop`) is `{}` in production (`app/helper/HelperServer.kt:195`); the exit happens in `HelperServer.answer` after the reply. It survives only for `HelperRequestHandlerTest:31`. Drop it and assert on the fake `EmulatorControl.releaseAll()` instead.

### Simplification review C10: Simplification review

**Unused in production:** `core/romm/Redact.kt` is used only by `RedactTest`. This overlaps comments suggestion 6 (wire it in or remove it).

### Simplification review C11: Simplification review

**Log tag:** `"SaveHallaHelper"` is declared six times and inlined twice in `app/helper/*` (`HelperMain:19`, `EventFollower:99`, `AppOps:23`, `HelperServer:255,267`, `OsFileOwnership:75`, `AppWaker:46`, `Signals:23`). Make it one `HelperNames.LOG_TAG`, so `logcat -s` can't miss a file because of a typo.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Removed unused Running imports, Tokens.FocusSlot, MAX_WALK_ENTRIES, the onStop test hook (FakeHelper calls its own after replying to a Stop) and Redact.kt; HelperNames.LOG_TAG is the helper's one log tag.
