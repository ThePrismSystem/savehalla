---
# savehalla-qdkf
title: Check the provenance of the first release after alpha.3
status: completed
type: task
priority: normal
created_at: 2026-12-26T15:14:46Z
updated_at: 2026-12-30T17:02:39Z
parent: savehalla-c0fr
---

The release workflow only runs on a tag, so its new release-checksum job is first used by the next release.

- [x] The release run succeeds, with the release-provenance jobs
- [x] savehalla-<version>.apk.intoto.jsonl is on the release
- [x] slsa-verifier accepts the APK with the README's command

## Summary of Changes

The release run of 0.1.0-alpha.4 made the provenance and attached it to the release. slsa-verifier accepts the APK with the command from the README.
