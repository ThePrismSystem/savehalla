---
# savehalla-03b8
title: Two-way sync and the launch check
status: completed
type: epic
priority: high
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T19:28:37Z
parent: savehalla-u9d5
---

Wrong decisions in two-way sync, pulls and the launch hold. PR 3.

## Summary of Changes

All 15 beans are done on fix/two-way-decisions (PR 3): RetroArch and WatermelonDS states match in two-way sync, pulls keep changed saves and conflict answers, RomM errors that won't go away aren't retried, the launch pull finishes or stops before the hold ends, pulls stop when the emulator starts, rematched games upload, pulled states are checked against RomM's hash, restore conflicts are reported as such, and RetroArch and WatermelonDS get version restores and the launch check.
