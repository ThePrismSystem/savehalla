---
# savehalla-i7lb
title: The first sync scans the game folders again and again
status: completed
type: bug
priority: normal
created_at: 2026-12-31T04:53:51Z
updated_at: 2026-12-31T05:22:49Z
parent: savehalla-s2cm
---

Each emulator whose settings name a game folder asks for a new scan, also when that folder is inside one already scanned. On the Thor five did. Scan only folders that are new.

## Summary of Changes

SaveHalla scans only folders that no scan has read yet. A folder inside a scanned one needs no scan. Files that gave no ID are opened again once a day, not at each scan.
