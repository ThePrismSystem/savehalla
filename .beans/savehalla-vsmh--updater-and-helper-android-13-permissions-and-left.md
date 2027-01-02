---
# savehalla-vsmh
title: 'Updater and helper: Android 13, permissions and leftovers'
status: completed
type: bug
created_at: 2027-01-01T22:20:17Z
updated_at: 2027-01-01T22:20:17Z
parent: savehalla-yugg
---

- [x] 11: self-updates on early Android 13
- [x] 20 to 23: install permission, cancelled installs, unanswered questions, ending an emulator too early
- [x] 16, 18, 19, 51: tests of the write guard, redirects, the automatic update check and the protocol version

## Summary of Changes

SaveHalla reads the signers of an APK with the old flag too, which the first versions of Android 13 need. Automatic
updates without the install permission are shown as off, and turning them on asks for it. One pure function decides
whether an automatic update runs, with a test for each thing it waits for. A cancelled install is no longer taken for
done, and an unanswered question holds the syncs for 1 minute. An emulator that closed less than 5 seconds ago counts
as open before a write. Device tests check that a download, a copy and a restore end what is left of a closed
emulator. The same check in the launch popup is for two builds with one folder and has no device test of its own. A
test keeps the helper's messages as they are for each protocol version.
