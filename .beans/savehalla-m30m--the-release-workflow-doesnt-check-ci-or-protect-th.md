---
# savehalla-m30m
title: The release workflow doesn't check CI or protect the signing key
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Require the commit's checks to have passed and read the key from a protected environment.

PR 7: Tests, scripts and CI. Found by: App code review (app:S16).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S16: The release workflow doesn't gate the signing key or check that CI passed

`.github/workflows/release.yml:82-128`. The signing secrets are read without a protected `environment`, so any workflow a writer pushes can read them if they are repository secrets. The tag only has to be on main; its checks may still be running or failed. Confirmed from the file; repository settings not checked. Fix: an environment limited to `v*` tags with a required reviewer, and a step that requires the commit's checks to be green.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The release workflow refuses a commit unless each of main's checks passed on it (scripts/commit-checks.sh), and signs in the environment named release. Limiting that environment to v* tags with a reviewer, and moving the four signing secrets into it, are repository settings the owner has to change.
