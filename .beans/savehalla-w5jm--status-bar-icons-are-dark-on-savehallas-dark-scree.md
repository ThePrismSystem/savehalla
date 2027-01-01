---
# savehalla-w5jm
title: Status bar icons are dark on SaveHalla's dark screens
status: in-progress
type: bug
priority: normal
created_at: 2026-12-31T22:16:51Z
updated_at: 2027-01-01T06:35:09Z
parent: savehalla-ps7n
---

If the device uses the light theme, the clock and icons of the status bar are dark, and you cannot read them on SaveHalla's dark background. MainActivity calls enableEdgeToEdge() without a dark style.
