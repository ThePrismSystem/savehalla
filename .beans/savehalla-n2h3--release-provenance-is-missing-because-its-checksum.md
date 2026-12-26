---
# savehalla-n2h3
title: Release provenance is missing because its checksum was dropped
status: completed
type: bug
priority: high
created_at: 2026-12-26T15:14:27Z
updated_at: 2026-12-26T15:14:46Z
---

The alpha.3 release run ended without SLSA provenance. GitHub dropped the signing job's hashes output ("may contain secret"), so the generator got no subjects.

- [x] Encode the checksum in a job that has no secrets
- [x] README, SECURITY.md and changelog: provenance starts after alpha.3

## Summary of Changes

The signing job uploads the checksum file as an artifact, and a new release-checksum job without secrets encodes it for the provenance generator. The docs and changelog no longer say alpha.3 has provenance. Checking the next release has its own bean in the backlog.
