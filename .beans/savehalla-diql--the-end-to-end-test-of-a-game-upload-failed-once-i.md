---
# savehalla-diql
title: The end-to-end test of a game upload failed once in CI
status: todo
type: bug
priority: normal
created_at: 2026-12-30T10:53:14Z
updated_at: 2026-12-31T19:00:41Z
parent: savehalla-13q6
---

aGameRommLacksIsUploaded waited 60 seconds for the game in RomM, and it did not arrive (run 52730696560, pull request 46). The cause is not known.

The test passed in the CI runs before it, and in 19 repeats on a local emulator. In 15 of these, all cores of the emulator were busy.

The test now adds the upload jobs and the stored upload records to its error. Use them if it fails again.

- [ ] Find the cause
- [ ] Correct it
