# Updates from within the app

Bean: `savehalla-mlgs`, for 0.1.0-alpha.13. Mockup: private artifact "SaveHalla updates".

## Why

Not every player uses Obtainium, and an update must be easy. The player must see what changed: before
the update if automatic updates are off, and after it if they are on.

## What the player gets

- **Settings, "Updates" row.** It shows the installed version and the time of the last check, with
  "Check now". If there is a new version, the button is "See what's new". The row also shows the
  download and any error.
- **Before an update.** A full screen shows the new version, the installed version, the release date,
  the size and the changelog. The buttons are "Update" (A) and "Later" (B). The D-pad and the left stick scroll.
- **Settings, "Automatic updates" switch.** It is off by default.
- **After an automatic update.** The same screen with the title "What's new" shows one time, when the
  player next opens SaveHalla. It also tells if the root helper runs.
- **Status screen.** If automatic updates are off and there is a new version, a small "Update ready"
  button is beside the sync mode. There is no notification.

If the player missed versions, the changelog has a section for each of them, the newest first. On an
upright phone, the buttons stay below the changelog.

## Goals and limits

- SaveHalla looks for a new version once a day, and when the player selects "Check now".
- A player on an alpha, beta or release candidate gets all newer versions. A player on a stable
  version gets stable versions only.
- An automatic update runs only on an unmetered network, while no watched emulator runs and no sync,
  restore or game upload is active.
- Automatic updates are not available in two cases, and the row tells why:
  - The helper starts from the Run script as Root menu. After an update, the player must start it
    again, and saves are not backed up until then.
  - Obtainium or a store installed SaveHalla. Then only that app updates automatically. "Check now"
    still works.
- Not included: a return to an older version, a choice of release channel, and updates of other apps.
- It would be a failure if an update stops backups without a message, interrupts a write to a save,
  or installs a file that did not pass all checks.

## Approaches

1. **Android's PackageInstaller (selected).** The app installs the update itself. The player allows
   SaveHalla to install apps one time. Android documents that an app can then update itself without a
   question on Android 12 and later. Android 11 always asks.
2. **The root helper installs the update.** Android never asks, but the helper gets the power to
   install apps, which makes an error in the helper much more dangerous. Not selected.
3. **Open the release page on GitHub.** This is the least work, but it does not make an update easier.
   Not selected.

The user agreed to approach 1 on 2026-12-31.

## Security

The download goes to SaveHalla's private folder. SaveHalla installs it only if all of these are true:

1. The SHA-256 is the one in the release's `.sha256` file.
2. The package name is that of SaveHalla.
3. The signing certificate is that of the installed app.
4. The version code is higher than the installed one, and is the one that the release's tag gives.

If a check fails, SaveHalla deletes the file, keeps the installed version and shows the reason. An
automatic update does not try that version again until the player selects "Try again".

The certificate is the check that protects against a changed release, because the SHA-256 comes from the
same page as the APK. Android also refuses a different certificate. SaveHalla does not check the
Sigstore signature or the SLSA provenance: that needs a large library, and the certificate already
proves who signed the APK.

SaveHalla contacts only GitHub, with HTTPS, and does not send data about the player or the device. The
rest of the app permits plain HTTP for RomM, so the update code must refuse it itself, also after a
redirect. The changelog is shown as text. Its links are not opened.

## How it works

- The list of releases comes from GitHub's API. GitHub sorts the releases of one day by name, so
  SaveHalla compares version codes and ignores the order. The code is calculated as in
  `scripts/release-version.sh`.
- The text of each release is that version's section of `CHANGELOG.md`, so the changelog needs no
  second source. SaveHalla stores it before the install, so "What's new" also works offline.
- The logic goes in `android/core` with unit tests: the versions, the choice of releases, the
  changelog, the checks and the conditions. The installer and the screens go in `android/app`.
- After an update, `BootReceiver` already starts the new helper. "What's new" reads its real state.
- If Android asks the player during an automatic update, SaveHalla does not open that question by
  itself. It shows "Update ready" instead.
- New permissions: `REQUEST_INSTALL_PACKAGES` and `UPDATE_PACKAGES_WITHOUT_USER_ACTION`.

## Tests

- Unit tests: a wrong checksum, a wrong certificate, a different package, a lower or equal version, a
  download that stops, a redirect to plain HTTP, GitHub not available or out of requests, releases of
  one day in the wrong order, missed versions, alpha and stable, and each condition that holds back an
  automatic update.
- Device tests: both screens and the Settings rows at 320x640 and 1920x1080, with touch and gamepad.
- By hand on the emulator before the release: an update from an older signed build, with and without
  the question from Android. This also confirms that the first update of a copy that a browser
  installed can run without a question. If it cannot, Android asks the first time only.

## Left to the builder

- The names and the structure of the classes, and the time of the daily check.
- The exact text, within the project's rules for text. The mockup says "Then Android asks you to
  install it". Say this only when Android will ask.
- Update `docs/how-it-works.md` (what SaveHalla sends to GitHub, and how often), the README and
  `CHANGELOG.md`.

Players on alpha.12 or older must get alpha.13 in the way that they do now. In-app updates start with
the version after it.
