---
# savehalla-7j15
title: A failed download can make other games on the same card report a conflict
status: completed
type: bug
priority: normal
created_at: 2027-01-01T19:18:32Z
updated_at: 2027-01-01T21:57:58Z
parent: savehalla-ps7n
---

When a download for one game fails after it wrote to a shared card or an Xbox drive, SaveHalla puts the save back. The time of the card changes, but TwoWayPulls.written does not. Thus later downloads to the same card in that run report a conflict. No save is lost. A fix must not hide a save that the player made in the meantime.

## Summary of Changes

A failed restore now tells which files went back, with their time before and after. The next downloads of that run know the card or drive again by its new time. This needs the file from before the restore to be the one the run knew, and its content now to be that of the safety copy. So SaveHalla still asks about a save that the player made in the meantime.
