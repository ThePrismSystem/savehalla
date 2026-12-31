---
# savehalla-hqax
title: The question about two saves always says 30 days
status: completed
type: bug
priority: normal
created_at: 2026-12-31T04:34:14Z
updated_at: 2026-12-31T05:22:49Z
parent: savehalla-s2cm
---

conflict_note, conflict_state_note and launch_conflict_note say that SaveHalla keeps a copy for 30 days. With Keep save backups set to Forever, this is wrong. The backup itself stays. Update the conflict screenshot in docs/screenshots with the fix, as it still shows the alpha.7 screen.

## Summary of Changes

The three notes have a form without the 30 days, for save backups that stay forever.
