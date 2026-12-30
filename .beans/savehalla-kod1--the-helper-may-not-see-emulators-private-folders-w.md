---
# savehalla-kod1
title: The helper may not see emulators' private folders when su starts it
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:38:32Z
parent: savehalla-o3hw
---

Android gives each app its own view of /data/data. A helper that su starts can stay in that view. Settings files then look absent, and SaveHalla uses the default save folder.

## Correction

Start su with the global mount namespace. At the start of a session, check that the private folders are visible, and stop with an error if they are not.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The app asks su for a shell in the global mount namespace. The helper checks at each greeting that it can see the folder of com.android.shell. If it cannot, it answers APPS_HIDDEN, and the app stops it and tells the player. A test on an Android 13 emulator showed that a helper in the namespace of the app is refused, and that a helper in the global namespace is accepted. No test with a real root manager was done.
