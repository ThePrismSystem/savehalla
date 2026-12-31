---
# savehalla-6sm1
title: Find a RetroArch game's core from its save folder
status: completed
type: feature
priority: normal
created_at: 2026-12-31T17:53:18Z
updated_at: 2026-12-31T18:52:32Z
parent: savehalla-13q6
---

A save in saves/<core>/ names the core, also without a history entry. If only one installed core plays the system, use it.

## Summary of Changes

The core comes from the save's folder, or is the only installed core for the system. Games without a RetroArch save are left out.

RetroArch's play time logs also name the core. A guess is refused when another game with the same file name could own the save.
