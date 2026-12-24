---
# savehalla-vx2z
title: Package names from the app aren't checked before they widen the helper's allowed folders
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T16:27:50Z
parent: savehalla-i33f
---

A name such as ../../data/adb or an empty name in Hello widens the folders the helper reads and writes. This only matters if SaveHalla itself is compromised, but then it turns that into full root.

PR 2: Security and the root helper. Found by: App code review, Core code review (code-app I3, code-core S1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I3: Package names in `Hello` aren't validated, so the root path policy can be widened with `..`

- **Where:** `P/helper/HelperServer.kt:186-188` (`packages = hello.packages.toSet()`), used by `PathPolicy` (`android/core/.../core/helper/PathPolicy.kt:31-35`), which builds `"/data/data/$pkg"` and canonicalizes it.
- **What goes wrong:** `Hello(packages=["../system"])` allows `/data/system/**`. `"../../data/adb"` allows Magisk's module folder, and a module written there means persistent root code execution. Any real package name also opens that app's private data. Only the app's UID can connect, so this needs code execution in the app first. But the app parses untrusted data with native code (sigil `restoreFrom` on units downloaded from RomM, which `network_security_config.xml` allows over cleartext http). A compromise of the app then becomes full root, not just access to emulator folders.
- **Fix:** In `onHello`, reject names that don't match the package-name regex `StartCommand` already has, or that contain `..`. Better still, intersect them with the packages in the bundled definitions: the helper runs from the same APK and can call `DefinitionLoader`.

### Core code review S1: Core code review

`core/helper/PathPolicy.kt:34`: package names from `Hello` are used unvalidated to build allowed roots. `""` allows `/data/data` and `".."` allows `/data`. The peer-UID check makes the app trusted, but a root helper should validate names itself (`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$`, as `StartCommand` already does).

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PackageNames.valid (StartCommand's package-name pattern, now shared) filters PathPolicy's packages, so "", ".." and paths allow nothing. EmulatorControl gains knows(pkg); HelperServer answers it from the bundled definitions, the definitions in its own APK's assets/emulators (read from the class path) and its own app ID, which HelperMain builds once. The handler refuses Hello, Watch (packages and hold) and Running naming any other package with BAD_REQUEST. Tests: PathPolicyTest.emptyAndDotDotPackagesAreRefused, HelperRequestHandlerTest.helloWithAPackageNoDefinitionNamesIsRefused and watchAndRunningCheckOfUnknownPackagesAreRefused. Helper tests now use org.pkg, since pkg isn't a package name.
