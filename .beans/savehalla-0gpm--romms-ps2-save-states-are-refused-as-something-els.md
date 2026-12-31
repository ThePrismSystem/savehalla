---
# savehalla-0gpm
title: RomM's PS2 save states are refused as something else
status: completed
type: bug
priority: normal
created_at: 2026-12-31T02:49:00Z
updated_at: 2026-12-31T03:00:23Z
parent: savehalla-pkrb
---

Need for Speed Most Wanted in NetherSX2: two states from RomM fail SaveHalla's check at each sync.

## Summary of Changes

PCSX2 packs states with Zstandard, which Java's zip reader refuses. The check now reads the archive's list with Commons Compress.
