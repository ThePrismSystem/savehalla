---
# savehalla-kzoj
title: Bring the docs, CI and issue form up to date
status: completed
type: task
created_at: 2027-01-02T04:39:30Z
updated_at: 2027-01-02T12:00:00Z
parent: savehalla-uo05
---

README, how it works, security policy, workflows, test reliability.

## Summary of Changes

- README, how it works, the security policy and the contributing page agree with the code of 0.1.0-beta.2. The README marks the emulators without a recorded test.
- SECURITY.md has a scope and the signature checks. CODE_OF_CONDUCT.md is new.
- The bug form asks for the RomM version, the text of the Status screen and a log, with the command for it.
- A release stays a draft until its provenance is attached. Renovate reads the advisories for Gradle packages.
- A weekly workflow runs the tests of a paused emulator on Android 15, and backs up a save with the release build. It did not run yet.
- The changelog check wants a new line under Unreleased. The two-way sync tests wait for the syncs under way, and other tests no longer depend on time.
- The Unreleased part of the changelog is in order of importance, with the same facts in fewer lines.
