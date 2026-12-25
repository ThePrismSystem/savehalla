---
# savehalla-4ndq
title: Other devices' names never show
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-24T23:18:05Z
updated_at: 2026-12-24T23:25:27Z
parent: savehalla-0wo0
---

Another device's name never shows. RomM 5.5.2 hides every other device from a token bound to a device (utils/auth.py require_token_device answers 404), so `RommSaveSync.deviceName` fails for any device but this one. The Versions list then shows the other device's ID, and the conflict screen leaves its name out.

RomM gives the name another way: a save listed with `device_id` carries `device_syncs`, one entry per device that synced it with its `device_name` (endpoints/saves.py `_build_save_schema`: "so clients can attribute the save to its creator").

Fix: list saves with this device's ID, take the origin device's name from `device_syncs`, keep it on a conflict when it's made, and drop the device lookup.

PR 6: Tests. Found by: Task 6.1's integration test of the device name lookup.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

Saves are listed with this device's ID, the origin device's name comes from device_syncs, and conflicts keep it; the device lookup is gone. The integration test checks another device's name against real RomM.
