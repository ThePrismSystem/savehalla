---
# savehalla-cis1
title: The first sync reads large files it does not need
status: completed
type: bug
priority: normal
created_at: 2026-12-31T04:53:51Z
updated_at: 2026-12-31T05:22:49Z
parent: savehalla-s2cm
---

Two RomM games with one ID make it hash a 3 GB PS2 disc, though one has the same file name and size. All other hashing waits for it. In Back up only, it also looks for the files of games that only RomM has a save of, which unpacked 199 GBA games on the Thor.

## Summary of Changes

A RomM game with the file's name and size is the match, unless the IDs differ. Only two-way sync looks for games that just RomM has a save of. Emulators of one system share what they read of a file.
