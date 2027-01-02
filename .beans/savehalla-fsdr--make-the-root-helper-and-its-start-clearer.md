---
# savehalla-fsdr
title: Make the root helper and its start clearer
status: completed
type: task
created_at: 2027-01-02T04:39:30Z
updated_at: 2027-01-02T04:39:30Z
parent: savehalla-uo05
---

Start file, reasons of a failed start, root managers, launch checks.

## Summary of Changes

SaveHalla makes the start file only when the player asks for it, and deletes it after 5 minutes. A failed start shows its reason on Status, in Settings and once in a notification. Where root fails, both screens offer the start file, and SaveHalla keeps that way once it works. Setup tells KernelSU and APatch players to allow SaveHalla first. After a refusal, SaveHalla does not ask su again by itself until a game closes or the player starts the helper.

The helper refuses an emulator folder that is a link to another place, ignores clones in other Android users, serves one package per connection in release builds, and reports a folder that it can't list. It looks at the package list only for SaveHalla's own user ID. It notes each hold, so the next helper lets a game continue that a killed one had paused. After an uninstall it removes its boot line and the start file.

The rule for when the launch popup may offer RomM's save is in core with unit tests. The device tests share one shell helper.
