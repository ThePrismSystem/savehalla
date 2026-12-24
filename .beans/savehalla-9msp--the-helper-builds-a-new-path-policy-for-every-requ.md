---
# savehalla-9msp
title: The helper builds a new path policy for every request
status: completed
type: task
priority: low
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T18:00:23Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: App code review (code-app S7).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### App code review S7: `P/helper/HelperServer.kt:185`

A new `PathPolicy` is built for every request. Each one lists `/mnt/media_rw` and canonicalizes (2 + volumes) × ~40 package paths, so a large backup pays this on every 1 MB `Read`. Fix: cache the policy per `Hello` and refresh the volumes occasionally.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Each connection keeps a PolicyCache: the path policy is built when a Hello names the packages, then reused, and built again every 60 seconds so an SD card put in later is served. Tests: PolicyCacheTest.policyIsBuiltOncePerHello, volumesAreLookedAtAgainAfterAWhile.
