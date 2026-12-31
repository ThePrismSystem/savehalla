---
# savehalla-9adc
title: Combine Status and Games into one screen
status: completed
type: feature
priority: normal
created_at: 2026-12-31T10:13:36Z
updated_at: 2026-12-31T10:55:26Z
parent: savehalla-s4gj
---

The player approved the mockup on 2026-12-31.

- [x] One list of all games on Status. Remove the Games tab
- [x] One line for each game: name, emulator, sync state, slots
- [x] Consoles in order of company, then release year. All start closed
- [x] The console name stays in view while its games scroll
- [x] Search by game name
- [x] Filters: All, Recent (last 20 synced), Needs an answer, Not backed up
- [x] L1 and R1 go to the previous or next console
- [x] Games that SaveHalla can't back up are grey, with a short reason. The details show the full reason
- [x] The list stays fast with hundreds of games

- [x] The two marks at the right of a row are a handheld and a cloud, in the style of the app's icons. Now both are the same block

## Summary of Changes

Status has one list, built in `core/status/StatusList.kt`, with search, filters and the consoles in order. The Games screen is gone. A handheld and a cloud show where the latest save is.
