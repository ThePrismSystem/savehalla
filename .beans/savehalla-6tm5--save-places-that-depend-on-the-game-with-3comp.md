---
# savehalla-6tm5
title: Save places that depend on the game, with 3comp
status: completed
type: task
priority: normal
created_at: 2027-01-01T08:50:40Z
updated_at: 2027-01-01T09:21:07Z
parent: savehalla-ps7n
---

Second half of PR 2: tasks 2.4, 2.5 and 2.7 of docs/superpowers/plans/2027-01-01-more-emulators.md. Branch refactor/definition-places.

## Summary of Changes

Place says where a part of a layout really is, from a setting or from a path that depends on the game. 3comp is the first app with such paths. A game without a save has its place too, so restores, safety copies and the records after a pull use it.
