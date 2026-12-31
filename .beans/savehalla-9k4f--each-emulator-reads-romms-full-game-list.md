---
# savehalla-9k4f
title: Each emulator reads RomM's full game list
status: completed
type: bug
priority: normal
created_at: 2026-12-31T07:13:09Z
updated_at: 2026-12-31T07:42:06Z
parent: savehalla-mmcp
---

CatalogSync.upToDate has no lock, so syncs that start together each read all of RomM's games (18,027 on the test device). Read the list once, and let the others wait for it. Keep each platform that was read, so a stopped read goes on from there.

## Summary of Changes

Done in the pull request for 0.1.0-alpha.10. The changelog has the details.
