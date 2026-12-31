---
# savehalla-w5jm
title: Status bar icons are dark on SaveHalla's dark screens
status: todo
type: bug
created_at: 2026-12-31T22:16:51Z
updated_at: 2026-12-31T22:16:51Z
parent: savehalla-c0fr
---

If the device uses the light theme, the clock and icons of the status bar are dark, and you cannot read them on SaveHalla's dark background. MainActivity calls enableEdgeToEdge() without a dark style.
