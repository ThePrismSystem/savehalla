---
# savehalla-mlgs
title: Check for updates and update from within the app
status: in-progress
type: feature
priority: normal
created_at: 2026-12-31T19:51:27Z
updated_at: 2026-12-31T21:56:53Z
parent: savehalla-wfo5
---

The player can update SaveHalla without a browser.

## What it does

- Settings has a button that checks for a newer release on GitHub. It shows the new version and its release notes.
- The player can download and install the update from the app.
- An option, off by default, updates automatically.

## Security: check all of these before the install

- [ ] The SHA-256 of the APK agrees with the checksum of the release
- [ ] The signing certificate of the APK is the one of the installed app. Android also refuses a different one, but the app must stop before that.
- [ ] The package name is correct, and the version code is higher than the installed one, so that nobody can offer an old version
- [ ] Downloads use HTTPS only, and the APK stays in the app's private storage until the install, so that no other app can change it after the check
- [ ] Find out if the app can also check the cosign signature or SLSA provenance of the release. A checksum from the same page does not help if the release itself is replaced.

## Questions for the design

- Install with Android's PackageInstaller, which asks the player, or with root, which does not ask? The root helper must not get a general command to install packages.
- When can an automatic update run? Not during a sync or a restore, not while a watched emulator runs, and only on a network that is not metered.
- An update stops the old helper, and the Run script as Root method needs the player to start it again. An automatic update can thus stop the backups of these players. Tell them, or do not offer it to them.
- How does the player select alpha versions or stable versions only?
- GitHub sorts the releases of one day by name as text, so compare the version codes and not the position in the list.
- Do nothing if a store or Obtainium installed the app, because that app does the updates.
- Say in docs/how-it-works.md that the app contacts GitHub, how often, and what it sends.

## Tasks

- [ ] Write the design and get the user's approval
- [ ] Build it, with tests for a wrong checksum, a wrong certificate, a lower version and a download that stops
- [ ] Update docs/how-it-works.md, the README and CHANGELOG.md

## Design

docs/superpowers/specs/2026-12-31-app-updates-design.md
