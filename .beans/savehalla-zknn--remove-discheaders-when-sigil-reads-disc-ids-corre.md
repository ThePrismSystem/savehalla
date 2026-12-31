---
# savehalla-zknn
title: Remove DiscHeaders when sigil reads disc IDs correctly
status: todo
type: task
priority: low
created_at: 2026-12-31T21:09:27Z
updated_at: 2026-12-31T21:09:27Z
parent: savehalla-c0fr
---

SaveHalla corrects two mistakes of sigil itself in library/DiscHeaders.kt: the ID 'CISO' for a GameCube or Wii .ciso file, and an ID for a file without a disc magic. They are reported in https://github.com/rommapp/argosy-sigil/issues/47. Sigil 2.3.0 still has both. The report is from savehalla-764r.

## Tasks

- [ ] Wait for a sigil release that corrects both
- [ ] Update the sigil AAR together with its hash (scripts/verify-sigil.sh)
- [ ] Remove DiscHeaders and its use in SyncGraph and UploadGamesWorker. Keep its test cases and run them against sigil.
- [ ] Make sure that games identified before are identified again if their ID changes
