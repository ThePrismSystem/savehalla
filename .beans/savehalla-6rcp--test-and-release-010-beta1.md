---
# savehalla-6rcp
title: Test and release 0.1.0-beta.1
status: completed
type: task
created_at: 2027-01-02T00:02:20Z
updated_at: 2027-01-02T00:02:20Z
parent: savehalla-yugg
---

- [x] Test the release build on the Thor
- [x] Get the user's approval for the tag and the release environment
- [x] Publish 0.1.0-beta.1 and check its signature
- [x] On the Thor, find 0.1.0-beta.1 from inside SaveHalla. The install waits for the owner, who has to let SaveHalla install apps

## Summary of Changes

0.1.0-beta.1 is published, and its APK has the checksum of the release and SaveHalla's certificate. On the Thor, nine
emulators synced with the release build. The test found a wrong row on the Status screen, which PR 92 fixed before the
release.
