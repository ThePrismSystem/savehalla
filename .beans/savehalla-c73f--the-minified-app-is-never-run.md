---
# savehalla-c73f
title: The minified app is never run
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Start the release build and its helper in CI and keep its mapping file.

PR 7: Tests, scripts and CI. Found by: App code review, Test coverage review (tests:S11, app:S15).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S11

- **S11. The minified release APK is built but never run.** R8 breaking a serializer, sigil's JNI or the helper's entry point would show up only in a release. Add a smoke run.

### App code review S15: The minified release APK is built but never run, and its R8 mapping is thrown away

`scripts/check-android.sh:36-38`, `scripts/device-test.sh:77`, `.github/workflows/release.yml:69-74`. Device tests install debug only, so an R8 fault in the helper's entry point, sigil's JNI or serialization would first show on a player's device. The rules read correctly today: HelperMain is kept, and sigil's AAR keeps its package. `forLog()` prints class names, which are obfuscated in release logs. Confirmed. Fix: start the helper and open the app once from a minified build in CI, and keep `mapping.txt` with each release.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

device-test.sh installs the minified release build signed with a key made for the run, starts its helper, opens the app with settings in place and waits until it's connected to the helper. Releases carry R8's mapping file.
