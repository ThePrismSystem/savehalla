---
# savehalla-3jne
title: Leftover Renovate rules
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Remove the rules that match nothing.

PR 7: Tests, scripts and CI. Found by: App code review (app:S18).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S18: Leftover Renovate rules

`renovate.json`: the npm devDependencies rule and the luarocks, Install-Module and npm patterns match nothing in this repository. Confirmed. Fix: remove them.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The npm rule and the manager for tools installed by pip, npm, luarocks and Install-Module are gone. Nothing in the workflows matched them.
