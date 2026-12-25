---
# savehalla-3x4n
title: Definitions accept fields they ignore
status: completed
type: task
priority: normal
tags:
    - pr-8
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:49:21Z
parent: savehalla-v9ew
---

Refuse them when a definition is loaded.

PR 8: Docs, types and simplification. Found by: Type design review (types:T13).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T13: Definition sources accept fields they ignore

- `C/definitions/GameFolderSource.kt:31,41` builds a SaveRootSource without `section`, so a TOML game folder source in a table never matches.
- `onlyIf` is only read for prefs-xml (`C/definitions/SaveRootSource.kt:86`), and is ignored for every other format.
- `StateRule.pattern` isn't compiled or checked for the `id` and `slot` groups until a sync.
- No shipped definition hits these today. Make sources a sealed hierarchy by format, or `require` that unused fields are null; check StateRule in `init`; have DefinitionLoader reject duplicate IDs and packages.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A definition doesn't load when a source has a section, preference condition, key pattern or element its format ignores, when a state pattern lacks the id or slot group, or when two definitions share an ID or a package. A TOML game folder source reads its table.
