---
# savehalla-xdaf
title: Fix the stores, game matching and the RomM client
status: completed
type: task
created_at: 2027-01-02T04:39:29Z
updated_at: 2027-01-02T04:39:29Z
parent: savehalla-uo05
---

Sheets matched by hash, redirects, private certificates, stored lists, uploads that were cut off.

## Summary of Changes

- A disc is no longer matched by the hash of its sheet. The player is asked, and wrong matches of beta.1 are let go.
- Short region codes, hacks and betas, RomM games without a file and more RomM systems are taken into account.
- The sign-in, saves and device codes never follow a redirect to another server. Certificates of the player's own
  authorities work, and missing permissions are named.
- Stored lists survive a clock that was ahead, damaged files and a full card. Files of beta.1 are in the tests.
- Uploads of discs that stopped between two tracks are completed.
