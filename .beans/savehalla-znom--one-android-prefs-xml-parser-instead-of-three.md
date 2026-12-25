---
# savehalla-znom
title: One Android prefs XML parser instead of three
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B6).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B6: Android prefs-XML parsing is written three times, with different capabilities

- `core/definitions/SaveRootSource.kt:79-89` (`preference`/`value`)
- `core/definitions/SaveFolders.kt:50-60` (`PerGameFolders.read`)
- `core/melonds/MelonPlanner.kt:65-94` (`Prefs`)
- All three walk `documentElement.childNodes`, filter to `Element` and key by `name`. Only `MelonPlanner.Prefs` reads string-set values and boolean `value` attributes.
- **Change:** move `Prefs` to `core/definitions` as `internal class PrefsXml` (byName, `text`, `flag`, `value`, `withPrefix`) and use it in all three.
- **Why:** a `prefs-xml` `saveRootFrom` or `saveFolders` key stored as a string set (as melonDS does) would read as nothing today.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

core/definitions/PrefsXml.kt reads Android settings files for SaveRootSource, PerGameFolders and MelonPlanner, string sets included (SaveRootSourceTest.aFolderStoredAsAStringSetIsRead); CHANGELOG Fixed line.
