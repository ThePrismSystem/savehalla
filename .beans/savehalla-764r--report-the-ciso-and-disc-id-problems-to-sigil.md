---
# savehalla-764r
title: Report the .ciso and disc ID problems to sigil
status: todo
type: task
priority: low
created_at: 2026-12-30T19:17:46Z
updated_at: 2026-12-31T19:00:41Z
parent: savehalla-c0fr
---

Sigil 2.0.0 gives the ID 'CISO' for a GameCube .ciso file, and takes any disc that starts with four letters for a GameCube game. SaveHalla corrects both itself (library/DiscHeaders.kt). RomM uses sigil too, so its title IDs have the same problem.

## Tasks

- [x] Ask the user before anything is sent
- [x] Report both problems to the sigil project: https://github.com/rommapp/argosy-sigil/issues/47
- [ ] Remove DiscHeaders when a sigil release has the correction

## Checked again on 2026-12-31

Sigil 2.3.0, its newest release, still has both problems (src/wii.c, sigil_extract_nintendo_disc).
