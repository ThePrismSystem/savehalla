---
# savehalla-qdkf
title: Check the provenance of the first release after alpha.3
status: todo
type: task
created_at: 2026-12-26T15:14:46Z
updated_at: 2026-12-26T15:14:46Z
parent: savehalla-c0fr
---

The release workflow only runs on a tag, so its new release-checksum job is first used by the next release.

- [ ] The release run succeeds, with the release-provenance jobs
- [ ] savehalla-<version>.apk.intoto.jsonl is on the release
- [ ] slsa-verifier accepts the APK with the README's command
