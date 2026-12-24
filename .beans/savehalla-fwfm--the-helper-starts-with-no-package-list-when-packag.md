---
# savehalla-fwfm
title: The helper starts with no package list when packages.list can't be read
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T17:50:19Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: Silent failure review (silent-failures M13).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M13: Silent failure review

`app/helper/HelperMain.kt:27`: failing to read packages.list (`getOrDefault("")`) is logged as "isn't installed". The app sees NoReply with no reason.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PackagesList.lookUp tells a package that isn't listed from a list that can't be read; HelperMain logs "Can't read /data/system/packages.list ..." and exits with its own code (4). Test: PackagesListTest.lookUpTellsMissingFromUnreadable.
