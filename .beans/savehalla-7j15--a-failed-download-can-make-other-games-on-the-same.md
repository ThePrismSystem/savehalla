---
# savehalla-7j15
title: A failed download can make other games on the same card report a conflict
status: todo
type: bug
created_at: 2027-01-01T19:18:32Z
updated_at: 2027-01-01T19:18:32Z
parent: savehalla-c0fr
---

When a download for one game fails after it wrote to a shared card or an Xbox drive, SaveHalla puts the save back. The time of the card changes, but TwoWayPulls.written does not. Thus later downloads to the same card in that run report a conflict. No save is lost. A fix must not hide a save that the player made in the meantime.
