---
# savehalla-yhrc
title: Release 0.1.0-alpha.13
status: completed
type: task
priority: normal
created_at: 2026-12-31T23:29:29Z
updated_at: 2027-01-01T05:38:59Z
parent: savehalla-wfo5
---

Tag, sign and publish the release after both pull requests are merged. Ask before the tag and before the release environment is approved.

## Summary of Changes

Published on 2027-01-01 from commit 566392a. The checksum, signing certificate, Sigstore signature and SLSA provenance of the published APK are correct. The first release run stopped before signing because the checks on main were not complete. GitHub's hourly request limit then stopped three of those checks, and they passed after a restart. Wait for the checks on main before the next tag.
