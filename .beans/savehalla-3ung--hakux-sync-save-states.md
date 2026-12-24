---
# savehalla-3ung
title: 'hakuX: sync save states'
status: scrapped
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:53:49Z
parent: savehalla-2asv
---

hakuX keeps states in files/native/states and SaveHalla doesn't sync them.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [ ] Write a test that fails because of this
- [ ] Fix it and see the test pass
- [ ] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Reasons for Scrapping

A hakuX state isn't a file on its own: native/state/cache.c stores the game's cache drives as copies in blobs/ beside the states, shared by all of the game's slots, and loading fails when a copy is missing. Uploading slot<n>.hxs alone would put states in RomM that can't be restored on another device, and the blobs can be hundreds of megabytes. Our hakuX fork keeps states on the device for the same reason. docs/emulators.md now says why states aren't backed up.
