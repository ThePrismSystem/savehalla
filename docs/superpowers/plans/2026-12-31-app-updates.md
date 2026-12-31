# Updates from within the app: implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** SaveHalla finds, checks and installs its own updates, and shows the changelog before or after.

**Architecture:** `core/update` holds all decisions (versions, releases, changelog, checks, conditions) and the GitHub client, tested on the JVM. `app/update` holds Android's PackageInstaller, a daily worker and the APK reader. One screen, `UpdateScreen`, shows the changelog in both cases as an overlay in `AppScreens`.

**Tech stack:** Kotlin, OkHttp 5.5.1, kotlinx.serialization, WorkManager, Compose, PackageInstaller.

**Spec:** `docs/superpowers/specs/2026-12-31-app-updates-design.md`

## Global constraints

- minSdk 30, targetSdk 36. No new library. No request to the root helper, so `HelperProtocol.VERSION` stays.
- Automatic updates are off by default.
- GitHub only, HTTPS only, also after a redirect. No data about the player or the device in a request.
- UI text, docs and changelog: ASD-STE100, humanizer, and Impeccable clarify for strings.
- Screens tested at 320x640/160 and 1920x1080/320. Patch coverage 90%.
- detekt: methods up to 60 lines, up to 10 functions for each file or class, up to 5 parameters.

## Review focus

1. The app stops between the install and the first start: "What's new" must still show, one time (Task 3).
2. An APK on disk from an earlier try is damaged or older: it is downloaded again, never installed (Task 2).
3. The player starts a game while an automatic update downloads: the conditions are read again just before the install (Task 3).
4. GitHub answers 403 because the network used up its requests: the row says to try again later, and the version stays known (Task 1).
5. A release has no APK yet, because its workflow still runs: it is not offered (Task 1).

## Task 1: releases and changelog

**Files:** create `core/update/AppVersion.kt`, `core/update/Release.kt`, `core/update/GitHubReleases.kt`; tests `AppVersionTest`, `ReleaseTest`, `GitHubReleasesTest`.

**Produces:**

```kotlin
data class AppVersion(val name: String, val code: Long, val isStable: Boolean) {
    companion object { fun ofTag(tag: String): AppVersion? }
}
@Serializable data class Release(val version: String, val code: Long, val publishedAt: String,
    val notes: String, val apkUrl: String, val sha256Url: String, val size: Long)
fun List<Release>.newerThan(installed: AppVersion): List<Release>   // newest first
class GitHubReleases(http: OkHttpClient, base: HttpUrl) {
    suspend fun list(): List<Release>                    // throws UpdateException
    suspend fun download(release: Release, into: File, onBytes: (Long) -> Unit)
    suspend fun sha256(release: Release): String
}
sealed class UpdateException : IOException { Unreachable; Busy /* 403, 429 */; Unusable }
sealed interface NoteLine { data class Heading(val text: String); data class Item(val text: String) }
fun notesOf(markdown: String): List<NoteLine>
```

- [ ] Write the failing tests:
  - `codesMatchTheReleaseScript`: `v0.1.0-alpha.1` gives 100001, `v0.1.0-alpha.12` 100012, `v0.1.0-rc.3` 100203, `v0.1.0` 100900; `v0.1`, `v0.1.0-dev.1`, `v0.100.0` and `v01.0.0` give null.
  - `ordersByCodeNotByPlace`: the list alpha.9, alpha.8, alpha.12, alpha.11 with alpha.10 installed gives alpha.12, alpha.11.
  - `aStableVersionIsOfferedStableOnesOnly`, and `anAlphaIsOfferedBoth`.
  - `aReleaseWithoutItsApkOrChecksumIsNotOffered`, and drafts are not offered.
  - `plainHttpIsRefusedAlsoAfterARedirect`: a redirect to `http://` throws `Unusable` and leaves no file.
  - `aDownloadThatStopsLeavesNoFile`, `aBodyLongerThanTheReleaseSaysIsStopped`, `busyIsToldApart` (403 and 429), `anAnswerThatIsNotJsonIsUnusable`.
  - `notesJoinWrappedLinesAndDropMarkup`: `- One\n  two` gives `Item("One two")`; backticks and link targets go; `### Fixed` gives `Heading("Fixed")`.
- [ ] Run `./gradlew :core:test --tests '*core.update*'`. Expected: they do not compile.
- [ ] Implement. `GitHubReleases` reads `repos/ThePrismSystem/savehalla/releases?per_page=100`, and uses a client with `followSslRedirects(false)` that also checks `isHttps` on each URL. Tests give an HTTPS MockWebServer with `HandshakeCertificates`.
- [ ] Run the tests. Expected: PASS. Commit `feat: read SaveHalla's releases from GitHub`.

## Task 2: the checks before an install

**Files:** create `core/update/ApkCheck.kt`, `core/update/UpdateDownload.kt`, `app/update/ApkFiles.kt`; tests `ApkCheckTest`, `UpdateDownloadTest`, `ApkFilesDeviceTest`.

**Consumes:** Task 1. **Produces:**

```kotlin
data class ApkFacts(val pkg: String, val code: Long, val certificates: Set<String>)
enum class ApkProblem { CHECKSUM, PACKAGE, CERTIFICATE, VERSION, UNREADABLE }
fun checkApk(sha256: String, expected: String, apk: ApkFacts?, installed: ApkFacts, release: Release): ApkProblem?
class UpdateDownload(source: GitHubReleases, dir: File, read: (File) -> ApkFacts?, installed: () -> ApkFacts) {
    suspend fun get(release: Release, onBytes: (Long) -> Unit): Result   // Ready(file) or Refused(problem)
}
object ApkFiles { fun read(context: Context, file: File): ApkFacts?; fun installed(context: Context): ApkFacts }
```

- [ ] Write the failing tests: one for each `ApkProblem`; `anEqualOrLowerCodeIsRefused`; `aCodeOtherThanTheTagsIsRefused`; `anExtraCertificateIsRefused`; `aRefusedFileIsDeleted`; `aFileFromBeforeIsCheckedAgain` (a damaged one is downloaded again).
- [ ] Run them. Expected: FAIL. Implement. Certificates are the SHA-256 of each signer from `GET_SIGNING_CERTIFICATES`, and the two sets must be equal.
- [ ] `ApkFilesDeviceTest.readsItsOwnApk`: the facts of `applicationInfo.sourceDir` equal `installed()`.
- [ ] Run the tests. Expected: PASS. Commit `feat: check an update before its install`.

## Task 3: state, conditions and the install

**Files:** create `core/update/UpdateState.kt`, `core/update/UpdateRules.kt`, `app/update/Updater.kt`, `app/update/Installer.kt`, `app/update/InstallReceiver.kt`, `app/update/UpdateWorker.kt`; modify `Settings.kt` (`autoUpdate: Boolean = false`), `SyncGraph.kt`, `SaveHallaApp.kt` (schedule), `BootReceiver.kt`, `AndroidManifest.xml`; tests `UpdateStateTest`, `UpdateRulesTest`, `InstallerDeviceTest`.

**Produces:**

```kotlin
@Serializable data class UpdateState(val checkedAtMs: Long = 0, val newer: List<Release> = emptyList(),
    val refused: Set<Long> = emptySet(), val problem: UpdateProblem? = null, val installing: Installing? = null,
    val whatsNew: WhatsNew? = null)
@Serializable data class Installing(val from: String, val releases: List<Release>, val automatic: Boolean)
@Serializable data class WhatsNew(val from: String, val releases: List<Release>, val atMs: Long)
fun UpdateState.afterStart(installedCode: Long, nowMs: Long): UpdateState
enum class AutoBlock { RUN_SCRIPT, OTHER_INSTALLER }
fun autoBlock(starter: String?, installer: String?, ownPackage: String): AutoBlock?
fun mayInstallNow(settings: Settings, block: AutoBlock?, busy: Boolean, emulatorRuns: Boolean): Boolean
class Updater { val state: StateFlow<UpdaterUi>; suspend fun check(); suspend fun install(automatic: Boolean) }
```

- [ ] Write the failing tests:
  - `whatsNewShowsOnceAfterAnAutomaticUpdate`: `afterStart` with the new code moves `installing` to `whatsNew`; a second start keeps it until it is closed.
  - `anUpdateThePlayerStartedShowsNothingAfter`, `anInstallThatDidNotHappenIsForgotten` (the old code still runs), `aNewerInstalledVersionDropsOldReleases`.
  - `aRefusedVersionWaitsForThePlayer`: automatic skips it, "Try again" clears it.
  - `obtainiumAndStoresUpdateItThemselves`, `aBrowserInstallMayUpdateItself` (package installers of Android and SaveHalla itself give null), `runScriptAsRootBlocks`.
  - `mayInstallNow` false for each of: switch off, block, busy, emulator runs.
- [ ] Run them. Expected: FAIL. Implement the core part. Run again. Expected: PASS.
- [ ] `Installer.commit(file, automatic)`: a `PackageInstaller` session of `MODE_FULL_INSTALL` with the size and the app's package name. On API 31 and later it has `USER_ACTION_NOT_REQUIRED`. It writes the checked file from private storage. `STATUS_PENDING_USER_ACTION` opens Android's question only if the player started the update. Otherwise it abandons the session, and "Update ready" stays.
- [ ] `UpdateWorker`: daily, needs a network. It checks, and if `autoUpdate` is on it waits for an unmetered network and an idle device state from `mayInstallNow`, takes `EmulatorLocks.withAllIdle`, reads the conditions again, and installs. If it is busy, it tries again after one hour.
- [ ] `InstallerDeviceTest.aPendingAutomaticInstallAsksNothing` with a fake session result.
- [ ] Permissions: `REQUEST_INSTALL_PACKAGES`, `UPDATE_PACKAGES_WITHOUT_USER_ACTION`. If `canRequestPackageInstalls()` is false, "Update" opens Android's page for it first, and automatic updates ask for it when the switch is turned on.
- [ ] Run lint and tests. Expected: PASS. Commit `feat: install updates with Android's installer`.

## Task 4: the screens

**Files:** create `ui/update/UpdateScreen.kt`, `ui/update/UpdateViewModel.kt`, `ui/settings/UpdateRows.kt`; modify `AppModels.kt`, `AppScreens.kt`, `SettingsScreen.kt`, `StatusScreen.kt`, `strings.xml`; tests `UpdateScreenDeviceTest`, `UpdateRowsDeviceTest`, `StatusScreenDeviceTest`.

**Consumes:** `Updater`, `NoteLine`, `WhatsNew`, `AutoBlock`.

- [ ] Write the failing device tests:
  - `updateShowsTheChangelogAndBothButtons`, `aUpdatesAndBWaits`, `theRightStickScrolls`, `eachMissedVersionHasItsHeading`.
  - `whatsNewNamesTheHelper` (running and stopped), and `continueClosesItForGood`.
  - `onAPhoneTheButtonsStayInSight` at 320 dp wide.
  - Settings: each state of the row in the mockup, the switch, and the reason for both blocks.
  - Status: `updateReadyOpensTheChangelog`, and no button if automatic updates are on.
- [ ] Run them. Expected: they do not compile. Implement from the mockup with `Tokens` and the type scale, after the project's Impeccable steps. `UpdateScreen` is two columns from 760 dp and one below that. It opens as an overlay after the questions, so a save question comes first.
- [ ] Run at both sizes. Expected: PASS. Look at screenshots of both sizes. Commit `feat: show what an update changes`.

## Task 5: documents and a real update

**Files:** modify `docs/how-it-works.md`, `README.md`, `CHANGELOG.md`, `SECURITY.md` if it lists what the app contacts.

- [ ] Write what SaveHalla asks GitHub, how often, and what it does not send. Tell how to update and what the switch does. Add the changelog lines.
- [ ] Sign two builds with a throwaway key, versions 100013 and 100014, with a local HTTPS server in place of GitHub in a debug build only. On my emulator (Android 13), install the first from a file. Check a manual update, an automatic one, a wrong certificate, and "What's new". Write down if the first automatic update asks. If it does, correct the spec, the docs and the text.
- [ ] Run `scripts/check-android.sh all`, `scripts/check-base.sh all`, `scripts/changelog.sh lint` and the device suite. Commit `docs: tell how SaveHalla updates itself`.
