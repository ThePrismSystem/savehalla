---
# savehalla-bh3x
title: Check for newer saves when a frontend starts a game in XenDroid
status: todo
type: feature
priority: low
created_at: 2027-01-02T10:58:25Z
updated_at: 2027-01-02T10:58:25Z
parent: savehalla-c0fr
---

A frontend can start XenDroid's game process directly. SaveHalla does not hold that process, so the check for a newer save does not run. docs/how-it-works.md says so. Other emulators with automatic states of their own, apart from RetroArch, also need a look.
