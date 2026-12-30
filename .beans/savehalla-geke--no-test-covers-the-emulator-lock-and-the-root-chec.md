---
# savehalla-geke
title: No test covers the emulator lock and the root check in the app
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-30T08:11:27Z
updated_at: 2026-12-30T10:03:27Z
parent: savehalla-05dt
---

The parts have tests, but no test sees if the app stops using them.

## Correction

Test that a restore refuses while the emulator runs, and that the app refuses a helper that is not root.

- [x] Done

## Summary of Changes

An end-to-end test restores a version while the emulator runs, and while another run has the lock. A device test gives the app a helper socket that is not root.
