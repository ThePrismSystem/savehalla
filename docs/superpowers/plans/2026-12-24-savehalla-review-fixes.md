# SaveHalla review fixes Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix every finding of the full codebase review of main at 702ee93 and of the emulator save-folder check, in seven PRs ordered by risk, then confirm on the Thor with real saves before the second alpha.

**Architecture:** No new modules. Each task fixes one or a few beans in place, test first. A fix that changes stored data loads what alpha.1 wrote. A PR that changes helper messages bumps `HelperProtocol.VERSION` once.

**Tech Stack:** Unchanged: Kotlin 2.4.21, AGP 9.5.3, Compose with Material 3, kotlinx.serialization, coroutines, OkHttp, WorkManager, libsu, argosy-sigil 2.0.0. No new dependencies; Task 2.9 turns on Gradle's own dependency verification.

**Spec:** the beans milestone `savehalla-u9d5` ("0.1.0-alpha.2: fix the codebase review"), 130 beans in 8 epics, tagged `pr-1` to `pr-7`. Each bean quotes the reviewers' findings with file locations and proposed fixes: read a task's beans (`beans show <id>`) before starting it. Behavior questions go back to `docs/superpowers/specs/2026-12-22-savehalla-design.md`.

Path shorthands as in the earlier plans: `core/`, `coreTest/`, `coreIt/`, `app/`, `appTest/`, `appDevice/`, `defs/`, `fixtures/`.

## Global Constraints

- Every constraint of the Phase 1 to 3 plans still holds: signed Conventional Commits of 72 characters or fewer, no emojis; feature branch, PR, merge commit; no GPL code, emulator facts only, each cited in the definition's `sources`; tiny synthetic test data; RomM 5.5.2; a safety copy before any replacement; the token and server address never logged.
- Each task: write the tests it names, run them and see them fail for the reason given, fix, run them and the module's suite, commit. Unit tests run with `nice ./gradlew :core:test --tests '<Class>'` or `nice ./gradlew :app:testDebugUnitTest --tests '<Class>'` in `android/`; device tests with `scripts/check-android.sh device`; integration tests with `scripts/check-android.sh integration`. Never two Gradle builds at once.
- Before each push: `scripts/check-base.sh all`, `scripts/check-shell.sh all`, `scripts/check-android.sh all`, `scripts/changelog.sh all`.
- Each PR adds CHANGELOG.md lines under Unreleased (Fixed, Security or Changed) for what a player would notice.
- Each PR sets its beans to completed with a `## Summary of Changes` and commits those bean files with the fix. Beans for later PRs stay local and untracked until their PR, so the security findings aren't public before their fix. Don't run `git clean` in this repo while beans are untracked.
- Stored data: `SyncRecords` and `Settings` changes load an alpha.1-shaped JSON fixture without losing records, answers or the sign-in.
- New UI text goes through Impeccable's clarify pass and the full humanizer pass before it is committed. Colours come only from the Memory card tokens; amber only for "needs an answer".
- Detekt: `EmulatorSync`, `PullRunner`, `LibraryScanner` and `SyncGraph` are at 10 functions. New helpers go on data types or as extensions in other files.
- Ask before merging each PR, and use the Thor only when the user says it's free.

## Decisions

Calls this plan makes. Each is cheap to change before its PR starts.

1. Record keys become `"<package>:<path>"` (package names can't contain `:`). Conflict and answer keys get the same prefix. On load, alpha.1 records keyed by path move to `"<record.pkg>:<path>"`; a record with no `pkg` (only pre-alpha builds wrote those) is dropped, which costs one extra upload or question for that game.
2. The running check sends `Running(id, look = listOf(pkg))`. The helper seeds its event follower with `look` and answers, without touching any client's watch or hold lists. Protocol version 5.
3. One classifier decides retry or stop for a failed run: `runFailureOf(e)`. A failure is stored per emulator in `SyncRecords.emulatorErrors`, notified once per new message, and cleared by the next clean run.
4. The Xbox restorer refuses with `RefusalCode.IO` instead of throwing, and `RestoreResult.Refused.code` becomes that enum.
5. Signing in to a different server clears the catalog, its refresh time, which-game answers and the game records, conflicts and answers. Watched emulators and folders stay.
6. When an address typed without a scheme fails over https, SaveHalla asks before trying http.
7. Backup-only slots become `"<device name> (<first 8 characters of the device ID>)"`. Versions also lists the old slot, so alpha.1 backups stay reachable.
8. A pulled state whose bytes don't match RomM's hash isn't written.
9. ARMSX1 is fixed after the Thor play test, in a small last PR with anything else the play test finds.
10. `.beans/` is left out of the typos and markdownlint checks: bean file names are cut-off titles, and bean bodies quote the review as written.
11. RetroArch and WatermelonDS get version restore and the launch check in this milestone (the user's call, 2026-12-24): Task 3.10.

## Review Focus

1. Updating from alpha.1 with records, conflicts, answers and a sign-in on disk: everything loads under the new keys and nothing is uploaded or asked again. Test: Task 1.2, `alphaOneRecordsMoveToPackageKeys`, and Task 4.1, `alphaOneSettingsLoad`.
2. An alpha.1 helper (protocol 4) still running when the updated app starts: the app restarts it before its first request. Test: Task 1.3, `HelperLauncherTest.olderProtocolHelperIsRestarted`.
3. A sync that fails the same way every 15 minutes: one notification, not one per retry. Test: Task 1.4, `SyncRecordsTest.sameFailureNotifiesOnce`.
4. An SD card removed while an emulator's save folder is on it: the emulator shows "can't read saves", no pull runs, nothing is deleted. Test: Task 1.8, `removedCardBlocksPullsAndSaysSo`.
5. RomM answering 200 with an HTML error page from a proxy: no save or state is overwritten and the game shows an error. Test: Task 3.8, `htmlPageInsteadOfAStateIsNotWritten`, and Task 4.7, `htmlPageInsteadOfASaveIsNotWritten`.

---

## PR 1: Stop silent data problems

Branch `fix/silent-data-problems`. Beans: savehalla-eoot, savehalla-e2wb, savehalla-iy9e, savehalla-eeol, savehalla-3a2m, savehalla-axuw, savehalla-xo0k, savehalla-mzs5, savehalla-8vfn, savehalla-808i, savehalla-9e3w, savehalla-14f1, savehalla-d5hz, savehalla-7hz0.

### Task 1.1: Beans in the repo, and device tests CI can trust (savehalla-eoot, savehalla-e2wb)

**Files:** `.beans.yml`, `.beans/` (milestone, epics, PR 1 beans), `_typos.toml`, `.markdownlint-cli2.jsonc`, `scripts/device-test.sh`, `tests/device-test.bats` (new), `appDevice/start/ScriptStarterDeviceTest.kt`, `appDevice/helper/HelperDeviceTest.kt`.

**Produces:** `instrument_passed <output file>` in `scripts/device-test.sh`, sourced by bats.

- [ ] Leave `.beans/` out of `_typos.toml` (`extend-exclude`) and `.markdownlint-cli2.jsonc` (`ignores`); `scripts/check-base.sh all` passes with the beans present.
- [ ] Red: bats `instrument_passed fails an OK run with a skipped test` (output with `OK (12 tests)` and an `AssumptionViolatedException` line returns non-zero) and `instrument_passed passes a clean run`.
- [ ] Green: `instrument_passed` accepts `^OK (` only with no assumption failures; with `CI=true`, a missing `ROMM_TEST_URL` fails the script.
- [ ] `ScriptStarterDeviceTest` restores an external helper in `@After`; `HelperDeviceTest` accepts every starter `device-test.sh` can produce. `scripts/check-android.sh device` passes with 0 skipped.
- [ ] Commits: `chore: track the review fixes in beans`, `ci: fail device tests that skip themselves`, `test: keep device tests independent of class order`.

### Task 1.2: One record per emulator and game (savehalla-iy9e)

**Files:** `core/backup/SyncRecords.kt`, `core/sync/Conflicts.kt`, `core/sync/TwoWayPlanner.kt`, `core/launch/LaunchCheck.kt`, `coreTest/backup/SyncRecordsTest.kt` (new), `coreTest/sync/TwoWaySyncTest.kt`, `coreTest/launch/LaunchCheckTest.kt`.

**Produces:** `fun recordKey(pkg: String, path: String): String`; `fun SyncRecords.game(pkg: String, path: String): GameRecord?`; `fun SyncRecords.keyedByPackage(): SyncRecords`, run after every load. `withGame(path, romId, pkg, change)` keeps its signature. `Conflict.key` is `recordKey(pkg, path)`, plus `#<slot>` for states.

- [ ] Red: `TwoWaySyncTest.twoPackagesOfOneGameKeepTheirOwnRecords`: two packages sync the same game in turn; a second run of each with nothing changed plans nothing, pulls nothing and records no conflict.
- [ ] Red: `LaunchCheckTest.secondPackageOfTheSameGameResumes`.
- [ ] Red: `SyncRecordsTest.alphaOneRecordsMoveToPackageKeys`: `"/sdcard/roms/a.gba"` with `pkg = "x"` becomes `"x:/sdcard/roms/a.gba"`, one with no `pkg` is dropped, and conflicts and answers move the same way.
- [ ] Green, then commit `fix: keep a separate sync record per emulator`.

### Task 1.3: The running check leaves launch holds alone (savehalla-eeol)

**Files:** `core/helper/HelperMessages.kt`, `core/helper/RunningCheck.kt`, the `HelperProtocol.VERSION` constant (to 5), `app/helper/HelperServer.kt`, `core/sync/TwoWaySync.kt`, `app/work/SyncEmulatorWorker.kt`, `coreTest/helper/HelperSessionTest.kt`, `appTest/start/HelperLauncherTest.kt`, `appDevice/helper/HelperHoldDeviceTest.kt`.

**Produces:** `data class Running(override val id: Long, val look: List<String> = emptyList())`; `sees(pkg)` sends only `Running(id, listOf(pkg))`; `TwoWay.running: suspend (String) -> Boolean` (simplify B14), with the worker passing `session::sees`.

- [ ] Red: `HelperSessionTest.seesSendsOnlyARunningRequest`; device `HelperHoldDeviceTest.holdsSurviveARunningCheck` (the service holds A, another session calls `sees(B)`, launching A is still held); `HelperLauncherTest.olderProtocolHelperIsRestarted`.
- [ ] Green, then commit `fix: check running emulators without changing launch holds`.

### Task 1.4: Sync failures are recorded, retried and shown (savehalla-3a2m, savehalla-axuw)

**Files:** `core/sync/RunFailure.kt` (new), `core/backup/SyncRecords.kt`, `core/sync/EmulatorSync.kt`, `app/work/SyncEmulatorWorker.kt`, `core/status/StatusModel.kt`, `core/status/StatusRows.kt`, `app/service/Notifier.kt`, `strings.xml`; tests `coreTest/sync/RunFailureTest.kt` (new), `EmulatorSyncTest`, `StatusModelTest`, `StatusRowsTest`.

**Produces:** `sealed interface RunFailure { val message: String }` with `Retry` and `Stop`; `fun runFailureOf(e: Throwable): RunFailure` (rethrows `CancellationException`; IO errors and RomM unreachable or 5xx retry, anything else stops); `@Serializable data class EmulatorError(val message: String, val atMs: Long)`; `SyncRecords.emulatorErrors: Map<String, EmulatorError>` by package; `fun SyncRecords.withEmulatorError(pkg: String, error: EmulatorError): Pair<SyncRecords, Boolean>`, true when the message is new and should be notified; `StatusInput.failing: Int`; `Summary.Failing(count: Int)`.

- [ ] Red: `RunFailureTest.ioRetriesAndOtherErrorsStop`; `EmulatorSyncTest.oneUnreadableStateFailsOnlyItsGame` (game A's state read throws, game B still uploads, A gets a `lastError`); `StatusModelTest.failingGamesChangeTheHeadline` (one failed row gives `Failing(1)`, below SignedOut and HelperStopped, above AllInRomm); `StatusRowsTest.failedRowsAreAlwaysListed` (25 rows, the oldest one failed, still shown); `SyncRecordsTest.sameFailureNotifiesOnce`.
- [ ] Green. The worker stores the error, notifies on a new message, returns retry or failure; a clean run clears it.
- [ ] Commits: `fix: record and report a failed sync`, `fix: show failing games in the Status headline`.

### Task 1.5: A failed restore always puts the safety copy back (savehalla-xo0k, savehalla-mzs5)

**Files:** `core/sync/PullRunner.kt`, the `RestoreResult` type, `app/xbox/XboxFolderRestorer.kt`, `core/backup/SyncRecords.kt`; tests `coreTest/sync/PullRunnerTest.kt`, `appTest/xbox/XboxFoldersTest.kt`.

**Produces:** `enum class RefusalCode` holding today's code strings as constants, with `IO` the only one that may have written files; `GameRecord.pendingPutBack: String? = null`, the safety copy's path.

- [ ] Red: `PullRunnerTest.restorerThatThrowsGetsItsCopyPutBack` (a fake restorer writes half, then throws; the files equal what they were before, and the outcome is Failed with the cause); `PullRunnerTest.failedPutBackIsRetriedFirst` (the record keeps `pendingPutBack` and an error saying a copy exists; the next run puts it back before planning and uploads nothing for that game until then); `XboxFoldersTest.writeErrorRefusesWithIo`.
- [ ] Green, then commit `fix: put the safety copy back when a restore fails`.

### Task 1.6: The helper survives unexpected errors and frees held emulators (savehalla-8vfn)

**Files:** `app/helper/HelperServer.kt`, `core/helper/HelperRequestHandler.kt`, `app/helper/OsFileOwnership.kt`, `app/helper/HelperMain.kt`; tests `coreTest/helper/HelperRequestHandlerTest.kt`, `appDevice/helper/HelperDeviceTest.kt`.

- [ ] Red: `HelperRequestHandlerTest.danglingSymlinkDoesNotEndTheWalk`, `HelperRequestHandlerTest.fileDeletedDuringAWalkIsSkipped`; device `HelperDeviceTest.requestThatThrowsGetsAFailureAndTheHelperStaysUp`.
- [ ] Green: each request catches `Exception` and answers `Failure(IO)`; `lstat` and `close` move inside the guard; an uncaught handler in `HelperMain` releases every hold and sends `SIGCONT` before exiting.
- [ ] Commit `fix: keep the helper running when a request fails`.

### Task 1.7: A failed launch check resumes the emulator (savehalla-808i)

**Files:** the launch guard and prompt in `app/launch/`, `app/service/SyncStatusService.kt`; test `appDevice/launch/LaunchPopupDeviceTest.kt`.

- [ ] Red: `LaunchPopupDeviceTest.errorWhileHeldStillResumes` (the offer throws; Resume is sent and the app keeps running).
- [ ] Green: `try`/`catch`/`finally { resume }` in `onHeld`, rethrowing cancellation; a `CoroutineExceptionHandler` on the service and receiver scopes.
- [ ] Commit `fix: resume a held emulator when the launch check fails`.

### Task 1.8: An unreadable folder is an error, not a missing one (savehalla-9e3w, savehalla-14f1)

**Files:** `app/helper/HelperRootAccess.kt`, `core/sync/LocalRootAccess.kt`, `core/sync/EmulatorSync.kt`, `core/sync/PullRunner.kt`, `core/status/StatusModel.kt`; tests `appTest/files/HelperRootAccessTest.kt` (new, with `FakeHelper`), `EmulatorSyncTest`, `PullRunnerTest`, `StatusModelTest`.

- [ ] Red: `HelperRootAccessTest.accessDeniedThrowsAndNotFoundIsMissing`; `EmulatorSyncTest.removedCardBlocksPullsAndSaysSo` (a root that existed last run now fails: an emulator error, no pulls, nothing deleted); `PullRunnerTest.stateCopyIsKeptWhenStatFails`; `EmulatorSyncTest.failedSettingsReadKeepsTheLastRoot` (the read fails: last run's root is kept, an error is recorded, `emulatorFolders` isn't emptied); `StatusModelTest.missingAllFilesAccessBlocks`.
- [ ] Green, then commit `fix: report save folders SaveHalla can't read`.

### Task 1.9: A profile question asks the player (savehalla-d5hz)

**Files:** `core/status/StatusModel.kt`, `app/service/Notifier.kt`, the profile picker's view model; test `StatusModelTest`.

- [ ] Red: `StatusModelTest.unansweredProfileNeedsAnAnswer`.
- [ ] Green: count it in "needs an answer", notify on `NeedsProfile`, queue a sync when a profile is picked.
- [ ] Commit `fix: ask which profile to back up instead of waiting`.

### Task 1.10: Signing in to another server starts fresh (savehalla-7hz0)

**Files:** `app/account/AccountRepository.kt`, `core/backup/SyncRecords.kt`; tests `appTest/account/AccountRepositoryTest.kt`, `EmulatorSyncTest`.

- [ ] Red: `AccountRepositoryTest.signingInToAnotherServerClearsItsData`; `EmulatorSyncTest.firstSyncOnANewServerUsesItsIds` (sign in to A, sync, sign in to B with another catalog: the catalog refreshes, A's answers are ignored, every game uploads with B's IDs).
- [ ] Green as in Decision 5, then commit `fix: forget the old server's games when signing in to another`.

---

## PR 2: Security and the root helper

Branch `fix/helper-security`. Beans: savehalla-bj8l, savehalla-vx2z, savehalla-svbq, savehalla-7te7, savehalla-wjax, savehalla-ysfk, savehalla-j7dm, savehalla-s7ef, savehalla-qe06, savehalla-7rk9, savehalla-6b6n, savehalla-9hcr, savehalla-b157, savehalla-vjhf, savehalla-fwfm, savehalla-54xf, savehalla-amm7, savehalla-60mi, savehalla-x2uh, savehalla-9msp. Changelog lines go under Security where they apply.

### Task 2.1: Pause only processes that belong to the emulator (savehalla-bj8l)

**Files:** `app/helper/HelperServer.kt`, `core/watch/EventLogParser.kt`, `app/helper/ProcessOwner.kt` (new); tests `appTest/helper/ProcessOwnerTest.kt` (new, with a fake `/proc` folder), `coreTest/watch/EventLogParserTest.kt`.

**Produces:** `class ProcessOwner(procRoot: Path, uids: Map<String, Int>)` with `fun owns(pid: Int, pkg: String): Boolean` (the `Uid:` line matches the package's UID and `cmdline` is the package name).

- [ ] On the emulator, check whether the fake emulator can write an `am_proc_start`-style event log line. Record the answer in the bean.
- [ ] Red: `ProcessOwnerTest.pidOfAnotherAppIsNotOwned`; if apps can write such lines, also `EventLogParserTest.linesNotFromSystemServerAreIgnored`.
- [ ] Green: no `SIGSTOP` and no close counted unless `owns(pid, pkg)`. Commit `fix: pause only processes that belong to the emulator`.

### Task 2.2: Check package names before they widen the helper's folders (savehalla-vx2z)

**Files:** `app/helper/HelperServer.kt` (`onHello`), `core/helper/PathPolicy.kt`; tests `PathPolicyTest`, `HelperRequestHandlerTest`.

- [ ] Red: `PathPolicyTest.emptyAndDotDotPackagesAreRefused`; `HelperRequestHandlerTest.helloWithAPackageNoDefinitionNamesIsRefused`.
- [ ] Green: names must match `StartCommand`'s package regex and be in the bundled definitions; both the server and `PathPolicy` check. Commit `fix: refuse package names the helper doesn't know`.

### Task 2.3: Link-safe writes and reads (savehalla-svbq, savehalla-9hcr)

**Files:** `core/helper/HelperFileWriter.kt`, `core/helper/HelperRequestHandler.kt`, `core/helper/PinnedFolders.kt` (new), the app's `Os` binding; tests `HelperWritesTest`, `HelperRequestHandlerTest`.

**Produces:** `interface PinnedFolders { fun open(root: Path, relative: Path): Int; fun pathOf(fd: Int, name: String): Path; fun close(fd: Int) }`: each component opened from the allowed root with `O_NOFOLLOW | O_DIRECTORY` (android.system.Os in the app, `NOFOLLOW_LINKS` on the JVM), writes and renames through `/proc/self/fd/<fd>/<name>`.

- [ ] Red: `HelperWritesTest.folderSwappedForALinkIsRefused` (a fake `PinnedFolders` swaps the folder after the check); `HelperRequestHandlerTest.readThroughALinkIsRefused`; `HelperRequestHandlerTest.fifoIsRefused`.
- [ ] Green: reads require a regular file opened without following links. Commit `fix: keep helper reads and writes inside the allowed folders`.

### Task 2.4: Test that only SaveHalla can talk to the helper (savehalla-7te7)

**Files:** `app/helper/HelperServer.kt`; tests `appTest/helper/PeerCheckTest.kt` (new), `appDevice/helper/HelperDeviceTest.kt`.

**Produces:** `fun accepts(peerUid: Int, appUid: Int): Boolean`.

- [ ] Red, green: `PeerCheckTest.otherUidsAreRefused`; device `HelperDeviceTest.otherAppsAreDisconnected` (the fake emulator connects and gets no answer). Commit `test: prove the helper refuses other apps`.

### Task 2.5: Ask before signing in over http (savehalla-wjax)

**Files:** `app/ui/setup/SetupSignIn.kt`, `strings.xml`; test `appDevice/ui/SetupDeviceTest.kt`.

- [ ] Red: `SetupDeviceTest.httpsFailureAsksBeforeHttp`.
- [ ] Green as in Decision 6, with new text through clarify and the humanizer. Commit `fix: ask before signing in over http`.

### Task 2.6: Written saves keep their owner, label, time and bytes (savehalla-ysfk, savehalla-vjhf, savehalla-b157)

**Files:** `core/helper/HelperFileWriter.kt`, `app/helper/OsFileOwnership.kt`, `core/sync/LocalRootAccess.kt`; test `HelperWritesTest`.

- [ ] Red: `HelperWritesTest.ownerFailureFailsTheWrite`, `HelperWritesTest.fatVolumesSkipTheOwner` (EPERM or ENOTSUP under `/mnt/media_rw` passes), `HelperWritesTest.fileTimeFailureIsReported`, `HelperWritesTest.writeIsForcedBeforeTheRename` (a recording channel sees `force(true)` before the move).
- [ ] Green, then commit `fix: fail a save write that can't set its owner or time`.

### Task 2.7: Reads end and calls fail instead of hanging (savehalla-s7ef, savehalla-qe06)

**Files:** `app/files/RootFileAccess.kt`, `app/helper/HelperRootAccess.kt`, `core/helper/HelperSession.kt`, `core/helper/HelperMessages.kt`, `app/helper/HelperServer.kt`; tests `appTest/files/RootFileAccessTest.kt`, `HelperSessionTest`, `HelperReplyTest`.

**Produces:** one helper read loop; `HelperSession.call(timeoutMs: Long = 30_000)`, with walks given 120 000 ms; `Hello`, `HelloOk` and `Failure` decoded with `ignoreUnknownKeys` as the version envelope.

- [ ] Red: `RootFileAccessTest.fileThatShrinksEndsTheRead` (an `IOException` saying the file changed); `HelperSessionTest.callTimesOut`; `HelperSessionTest.encodeFailureLeavesNoPendingCall`; `HelperReplyTest.helloFromANewerHelperStillDecodes`.
- [ ] Green, then commit `fix: stop helper reads and calls from hanging`.

### Task 2.8: Events, wakes and helper state aren't lost (savehalla-7rk9, savehalla-6b6n, savehalla-x2uh, savehalla-j7dm, savehalla-fwfm, savehalla-54xf)

**Files:** `core/helper/HelperSession.kt`, `app/helper/EventFollower.kt`, `app/helper/AppWaker.kt`, `app/work/StartHelperWorker.kt`, `app/work/SyncGraph.kt`, `app/helper/HelperMain.kt`, `app/start/ThorServiceStarter.kt`; tests `HelperSessionTest`, `appTest/helper/EventFollowerTest.kt` (new), `HelperLauncherTest`, `StatusModelTest`.

- [ ] Red: `HelperSessionTest.eventsPastTheBufferDropTheOldest` (buffer 256, oldest dropped, a warning logged); `EventFollowerTest.missedDeathIsFound`, `EventFollowerTest.restartsResetAfterALongRun`; `HelperLauncherTest.thorStarterRuntimeErrorIsFailed`; `StatusModelTest.helperStartsAsNotRunning`.
- [ ] Green: a failed `am broadcast` is logged with its exit code and tried once more; an unreadable `packages.list` gets its own reason. Commit `fix: keep helper events and wakes from getting lost`.

### Task 2.9: CI keeps SELinux on, the build verifies dependencies (savehalla-amm7, savehalla-60mi, savehalla-9msp)

**Files:** `scripts/device-test.sh`, `android/gradle/verification-metadata.xml` (new), `app/helper/HelperServer.kt`; test `appTest/helper/PolicyCacheTest.kt` (new).

- [ ] `device-test.sh` runs the refusal probe and one write test with SELinux enforcing, then the rest permissive, and says why.
- [ ] Generate `verification-metadata.xml` with `--write-verification-metadata sha256`; check that Renovate's Gradle PRs update it, or add a CI step that does.
- [ ] Red, green: `PolicyCacheTest.policyIsBuiltOncePerHello`.
- [ ] Commits: `ci: run helper refusal tests with SELinux enforcing`, `build: verify Gradle dependencies`, `perf: build the helper's path policy once per connection`.

---

## PR 3: Two-way sync and the launch check

Branch `fix/two-way-decisions`. Beans: savehalla-l0tc, savehalla-6xq0, savehalla-b7dq, savehalla-fcjx, savehalla-0xov, savehalla-1xiq, savehalla-zlny, savehalla-8uyz, savehalla-n76n, savehalla-sj5b, savehalla-ymvl, savehalla-d3yu, savehalla-ukn5, savehalla-5xfh, savehalla-cvbh, savehalla-ar58.

### Task 3.1: RetroArch and WatermelonDS states match RomM's (savehalla-l0tc)

**Files:** next to `StateRule.matches`, `core/sync/TwoWayPlanner.kt`, `core/backup/BackupPlanner.kt`; tests `TwoWayPlannerTest`, `EmulatorSyncGroupsTest`.

**Produces:** `fun EmulatorDefinition.stateSlot(fileName: String, target: GameTarget): Pair<StateRule, Int>?`, passing `stemOf(target.contentPath)`, used by both planners.

- [ ] Red: `TwoWayPlannerTest.stateNamedAfterTheGameMatches`; `EmulatorSyncGroupsTest.twoWayPullRestoresIntoTheCoreFolder`.
- [ ] Green, then commit `fix: match RetroArch and WatermelonDS states in two-way sync`.

### Task 3.2: A state pull leaves a changed save to upload (savehalla-6xq0)

- [ ] Red: `TwoWaySyncTest.statePullLeavesAChangedSaveToUpload`.
- [ ] Green: track pulls as `PulledItem(path: String, slot: Int?)` and replace only their snapshot entries. Commit `fix: keep a changed save after pulling only a state`.

### Task 3.3: One retry rule (savehalla-fcjx)

**Produces:** `val RommException.retryable: Boolean` (unreachable, or HTTP 500 and up), used in all three places.

- [ ] Red: `RommClientTest.onlyUnreachableAnd5xxRetry`; `TwoWaySyncTest.rommRefusalFallsBackToBackupOnly` (a 4xx while listing records an emulator error and uploads to the shared slot with `overwrite=false`).
- [ ] Green, then commit `fix: stop retrying RomM errors that won't go away`.

### Task 3.4: Answers outlive failed pulls (savehalla-0xov, savehalla-cvbh)

- [ ] Red: `TwoWaySyncTest.failedPullKeepsTheAnswer`; `PullRunnerTest.helperGoneEndsTheRunForARetry`; `TwoWaySyncTest.runningEmulatorWaitsForItsPull` with an answer present; `TwoWaySyncTest.retryMidPullKeepsTheAnswers`; a state-slot answer (Keep RomM for slot 1) is used.
- [ ] Green: `PullRunner` rethrows `HelperGone`; only succeeded steps drop their answers; the conflict screen shows the last error. Commit `fix: keep conflict answers when a pull fails`.

### Task 3.5: The launch hold covers its pull (savehalla-b7dq, savehalla-1xiq, savehalla-zlny, savehalla-ukn5)

**Files:** `core/launch/LaunchCheck.kt`, `core/watch/LaunchGate.kt`, the launch prompt in `app/launch/`, `app/helper/HelperServer.kt` (`AllowOverlay`); tests `LaunchCheckTest`, `LaunchGateTest`, `LaunchPopupDeviceTest`.

- [ ] Red: `LaunchCheckTest.popupDeadlineLeavesTimeForThePull` (deadline = hold start + hold limit − 15 s pull budget); `LaunchCheckTest.releaseDuringThePullStopsBeforeWriting` (records a conflict instead); `LaunchPopupDeviceTest.failedPullIsShownAndRecorded` (signed out marks the account signed out); `LaunchCheckTest.noOverlayRecordsAConflictAndNotifies`; a timed-out check logs how long the walk took.
- [ ] Green: `AllowOverlay` answers `Failure` when appops exits non-zero. Commit `fix: finish or stop a launch pull before the hold ends`.

### Task 3.6: Pulls and other syncs don't overlap (savehalla-n76n, savehalla-d3yu, savehalla-ymvl)

- [ ] Red: `TwoWaySyncTest.emulatorStartedDuringPullsDefersTheRest`; `PullRunnerTest.backupAfterARestoreKeepsTheRestoresState`; `EmulatorSyncGroupsTest.signedOutCoreStopsTheRun`.
- [ ] Green: check `running` before each game's pull; a per-core run stops at the first outcome that isn't Done. Commit `fix: stop pulling when the emulator opens mid-sync`.

### Task 3.7: Back up only uploads a rematched game (savehalla-8uyz)

- [ ] Red: `EmulatorSyncTest.rematchedGameUploadsInBackupOnly` (upload to ROM 7, answer ROM 8, collector says unchanged: one upload to ROM 8).
- [ ] Green: a record for another ROM forces the upload. Commit `fix: upload a game's save after it's matched to another ROM`.

### Task 3.8: A pulled state must match RomM's hash (savehalla-5xfh)

- [ ] Red: `PullRunnerTest.htmlPageInsteadOfAStateIsNotWritten`.
- [ ] Green as in Decision 8. Commit `fix: check a pulled state before writing it`.

### Task 3.9: Versions reports a conflict as a conflict (savehalla-sj5b)

- [ ] Red: `VersionsTest.conflictIsReportedAsAConflict`.
- [ ] Green with new text through clarify and the humanizer. Commit `fix: report a restore conflict as a conflict`.

### Task 3.10: Restore versions and check at launch for RetroArch and WatermelonDS (savehalla-ar58)

**Files:** `core/sync/Versions.kt`, `core/sync/EmulatorSync.kt` (the per-core and melonDS skips around lines 161 and 386), `core/launch/LaunchCheck.kt`, the per-core and melonDS planners; tests `VersionsTest`, `EmulatorSyncGroupsTest`, `LaunchCheckTest`, `MelonPlannerTest`.

- [ ] Read how per-core (RetroArch) and melonDS-layout (WatermelonDS) games are found and saved today, and record the design as a ruling: how `glance()` finds the game's save target for each, and where the launch check gets its local state.
- [ ] Red: `VersionsTest.retroArchVersionRestoresIntoTheCoreFolder` (the restore writes into the game's core save folder, with a safety copy first); `VersionsTest.watermelonDsVersionRestoresBesideTheGame` (or into the picked folder, and as `.srm` when that setting is on); `LaunchCheckTest.retroArchNewerRommSaveIsOffered`; `LaunchCheckTest.watermelonDsNewerRommSaveIsOffered`.
- [ ] Green; update docs/how-it-works.md and docs/emulators.md where they say these two can't restore. Commit `feat: restore versions and check at launch for RetroArch and WatermelonDS`.

---

## PR 4: Background work, sign-in and stored state

Branch `fix/reliability`. Beans: savehalla-5vv8, savehalla-uo4f, savehalla-pne1, savehalla-d37u, savehalla-2yao, savehalla-gerh, savehalla-1v80, savehalla-v646, savehalla-oe5u, savehalla-hwww, savehalla-cjr2, savehalla-6knd, savehalla-6u2d, savehalla-zzax, savehalla-332b, savehalla-7ewt, savehalla-1986, savehalla-ff1b, savehalla-29vp, savehalla-8bof, savehalla-azwp, savehalla-03cd.

### Task 4.1: Stored data survives updates and damage (savehalla-2yao)

**Files:** `core/store/JsonFileStore.kt`, every persisted enum; test `JsonFileStoreTest`, `SettingsTest`.

- [ ] Red: `JsonFileStoreTest.unknownEnumValueLoads`; `JsonFileStoreTest.damagedFileFallsBackToTheBackup` (`.bak` from the last good write); `JsonFileStoreTest.resetIsReported`; `SettingsTest.alphaOneSettingsLoad`.
- [ ] Green: `@SerialName` with today's names on persisted enum constants. Commit `fix: keep settings and records through updates and damage`.

### Task 4.2: One account type (savehalla-1v80)

**Produces:** `sealed interface Account { SignedOut(server: String?); SignedIn(server, deviceId, scopes); TokenRefused(server, deviceId) }` and `Settings.signedIn: SignedIn?`, loading alpha.1's four fields.

- [ ] Red: `SettingsTest.alphaOneSignInBecomesAnAccount`; `AccountRepositoryTest.signOutCancelsGameUploads`.
- [ ] Green; Task 1.10's server check moves onto `Account`. Commit `fix: stop uploading games after signing out`.

### Task 4.3: Platforms compared one way (savehalla-v646)

**Produces:** `fun PlatformSlugs.anyOf(platforms: Collection<String>, slug: String?): Boolean`, `fun EmulatorDefinition.plays(game: LocalGame): Boolean`, used at all six sites.

- [ ] Red: `InstalledEmulatorsTest.bananaNativeCountsSwitchTwoGames`; `GameListTest.switchTwoGroupsWithSwitch`.
- [ ] Green, then commit `fix: count Switch 2 games for Banana Native`.

### Task 4.4: The catalog covers every watched platform (savehalla-gerh)

**Produces:** `fun Settings.watchedPlatforms(definitions: List<EmulatorDefinition>): Set<String>`; `CatalogCache` stores the slugs it was built for; one refresh function for the sync and the upload worker.

- [ ] Red: `CatalogSyncTest.newlyWatchedPlatformRefreshesTheCatalog`.
- [ ] Green, then commit `fix: refresh RomM's game list when a new emulator is watched`.

### Task 4.5: Walks and scans don't hide files (savehalla-uo4f, savehalla-pne1, savehalla-5vv8, savehalla-oe5u)

`Entries` gains `truncated: Boolean` (protocol version 6).

- [ ] Red: `HelperRequestHandlerTest.walkPastTheLimitSaysTruncated`; `EmulatorSyncTest.truncatedWalkPlansNoPulls`; `LibraryScannerTest.unreadableFileIsSkipped`; `LibraryScannerTest.unavailableFolderKeepsItsGames`; `SafetyCopiesTest.folderThatCantBeMadeThrows`; `BackupRunnerTest.cardReadErrorIsTheGamesError`.
- [ ] Green, then commit `fix: say when a folder walk or library scan falls short`.

### Task 4.6: A backup slot per device (savehalla-d37u)

- [ ] Red: `SettingsTest.uploadSlotIncludesTheDeviceId`; `VersionsTest.listsTheOldSlotToo`.
- [ ] Green as in Decision 7, with a Changed line in the changelog. Commit `fix: give each device its own backup slot`.

### Task 4.7: Background work that isn't dropped (savehalla-hwww, savehalla-cjr2, savehalla-6knd, savehalla-1986, savehalla-29vp, savehalla-8bof, savehalla-azwp, savehalla-ff1b, savehalla-6u2d)

- [ ] Red, one test each: the worker retries when the helper can't start (success only for no root or needs the player); the 6-hour check skips an emulator the helper sees running; a setting change during a helper start is kept (`APPEND_OR_REPLACE`); signing in again queues a sync of each watched emulator; a local write failure during a download is its own error (`htmlPageInsteadOfASaveIsNotWritten` covers a 200 with the wrong body); a 2xx upload with an unreadable answer is found in RomM's list by hash before uploading again; Status says when notifications are off; cancellation isn't swallowed; store writes run on `Dispatchers.IO`.
- [ ] Green, then commits per fix, `fix:` scoped to what changed.

### Task 4.8: Sign-in and matching errors (savehalla-zzax, savehalla-332b, savehalla-7ewt, savehalla-03cd)

- [ ] Red: `TokenVaultDeviceTest.damagedTokenFileIsAnError` (IV length checked; a keystore error is an `IOException` that retries, not a sign-out); `SetupDeviceTest.rommRefusalIsNotShownAsUnreachable`; `DeviceSignInTest.oneFailedPollKeepsWaiting`; `MatcherTest.hashMatchOnAnotherPlatformIsIgnored`.
- [ ] Green, then commit `fix: tell sign-in errors apart and keep polling`.

---

## PR 5: Emulator save folders

Branch `fix/emulator-save-folders`. Beans: savehalla-oj25, savehalla-ksjg, savehalla-29s3, savehalla-ed27, savehalla-ye7i, savehalla-pui9, savehalla-k9nj, savehalla-hqo0, savehalla-3ung, savehalla-0lnw. Each task confirms the setting in the emulator's source first and cites it in the definition's `sources`, adds a fixture under `fixtures/`, a `DefinitionFixturesTest` case, and a line in `docs/emulators.md`.

- [ ] Task 5.1 (savehalla-oj25): Eden and Eden Duo read `[Data Storage] save_directory` and `nand_directory` in `config.ini`; saves under `<folder>/user/save/`. Check how Eden escapes the path before parsing. Test `edenReadsMovedSaveAndNandFolders`.
- [ ] Task 5.2 (savehalla-ksjg, savehalla-29s3, savehalla-ed27): Dolphin reads the Wii NAND Root, a game's `GameSettings/<ID>.ini` `SlotA` and `MemcardAPath`, `MemcardAPath` and `GCIFolderAPathOverride` in `Dolphin.ini`, and the old `/sdcard/dolphin-emu`. Tests `dolphinReadsTheWiiNandRoot`, `dolphinGameSettingsMoveItsCard`, `dolphinIniMovesCardsAndGciFolders`.
- [ ] Task 5.3 (savehalla-ye7i): RetroArch reads core, content folder and game overrides for save and state folders, the most specific first. Test `retroArchGameOverrideWins`.
- [ ] Task 5.4 (savehalla-pui9): DuckStation reads `[MemoryCards] Directory`, `[Folders] SaveStates`, `Card1Path`, `Card2Path` and `gamesettings/<serial>.ini`. Test `duckStationGameSettingsMoveItsCards`.
- [ ] Task 5.5 (savehalla-k9nj): NetherSX2 and ARMSX2 read ARMSX2's `systemDir` and `PCSX2.ini` `[Folders] MemoryCards` and `Savestates`. Test `armsx2ReadsItsSystemFolder`.
- [ ] Task 5.6 (savehalla-hqo0): XenDroid reads `content_root_secondary`. Test `xenDroidReadsTheSecondaryRoot`.
- [ ] Task 5.7 (savehalla-3ung): hakuX syncs `files/native/states`. Test `hakuXStatesAreBackedUp`.
- [ ] Task 5.8 (savehalla-0lnw): `home:` tree IDs map to the shared Documents folder. Test `DocumentTreeTest.homeTreeIsDocuments`.
- [ ] Commits per emulator: `fix: read <emulator>'s moved save folders`.

---

## PR 6: Tests

Branch `test/contracts-and-flows`. Beans: savehalla-3dkv, savehalla-elen, savehalla-ejvn, savehalla-eete, savehalla-esvx, savehalla-g96x, savehalla-04z4, savehalla-5awm, savehalla-iggz, savehalla-lc7l, savehalla-0by1, savehalla-71vk, savehalla-9015, savehalla-rho5, savehalla-a76j. Most new tests here should pass at once, since PRs 1 to 5 fixed what they cover; a test that fails is a new finding and gets its own bean and fix.

- [ ] Task 6.1 (savehalla-3dkv): `RommIntegrationTest` pins the uploaded save's hash, the granted scopes, RomM's ROM hashes against `FileHasher` for the repo's test files, the device name lookup and the save list filtered by two ROM IDs. `DeviceTokenDto.scopes` loses its empty default; a missing field is an error. First test of this task: `signInRejectsAMissingScopesField` (red).
- [ ] Task 6.2 (savehalla-elen): instrumented tests for `ConflictViewModel`, `WhichGameViewModel` and `UploadGamesViewModel` that check the stored answer and the queued work; the three lambda tests are renamed `...CallsBackWith...`.
- [ ] Task 6.3 (savehalla-ejvn, savehalla-eete, savehalla-esvx, savehalla-04z4, savehalla-iggz, savehalla-lc7l, savehalla-0by1): end-to-end tests compare state bytes, launch a third time with nothing changed, resolve a conflict both ways, deny sign-in, upload a game RomM lacks, answer which game, and pull a state in two-way.
- [ ] Task 6.4 (savehalla-g96x, savehalla-5awm, savehalla-71vk): device tests for the sync worker (offline retries, a revoked token signs out), starting the helper with `su` and restarting an older one, and finding a moved save folder through the helper.
- [ ] Task 6.5 (savehalla-9015, savehalla-rho5, savehalla-a76j): tighten the weak unit, device and integration tests the beans list, merge the duplicated pairs, and replace constant-coupled assertions with behavior.
- [ ] Commits: `test:` per task.

---

## PR 7: Docs, comments and cleanup

Branch `chore/docs-and-cleanup`. Beans: savehalla-hx5g, savehalla-oc6j, savehalla-fzik, savehalla-8ijs, savehalla-lhjx, savehalla-a4ap, and the 26 beans of epic `savehalla-bgm3`. Behavior stays the same except where a bean says otherwise; the full suite stays green after each commit.

- [ ] Task 7.1 (savehalla-hx5g, savehalla-oc6j): read RomM 5.5.2's save upload handling and try it on the test server: what does RomM keep when no version limit is sent? Then fix the Off text in `strings.xml`, PRODUCT.md and how-it-works, or the code if Off should keep only the newest.
- [ ] Task 7.2 (savehalla-fzik, savehalla-8ijs, savehalla-a4ap, savehalla-lhjx): fix how-it-works, PRODUCT.md, the README and the emulator guide, and every comment the code comments bean lists. Text through the humanizer.
- [ ] Task 7.3 (savehalla-3pm8, savehalla-ezue): one file hash function, with `PullRunnerTest.pulledStateHashesLikeABackup`; one RomM save list, with `VersionsTest.focusPanelAndVersionsAgree`.
- [ ] Task 7.4: the remaining simplification beans (savehalla-nlb6, savehalla-u46a, savehalla-80yx, savehalla-v47f, savehalla-56ar, savehalla-eo14, savehalla-tjaw, savehalla-znom, savehalla-1umc, savehalla-hi82, savehalla-hv3y, savehalla-qm2w, savehalla-k10i, savehalla-vlbu, savehalla-hrif, savehalla-ev49, savehalla-8pv9, savehalla-xxxz), one commit each.
- [ ] Task 7.5: the type beans (savehalla-1svn, savehalla-x63s, savehalla-05q6, savehalla-qucs, savehalla-p4tq, savehalla-8pxt). For savehalla-05q6, `DefinitionLoaderTest.sourceMissingItsKeyFailsAtLoad` first.
- [ ] Commit this plan with the PR.

---

## After PR 7: the Thor play test

- [ ] When the user says the Thor is free: check no game is running, install the release build, and keep Thor time short.
- [ ] With the user's saves in every emulator, including moved and per-game save folders: close each emulator and check its save and states reach RomM; restore one version; in two-way, check the launch question for an emulator that has it.
- [ ] Look at ARMSX1's private settings after a data folder has been picked (savehalla-83zh), then fix it (savehalla-cfmg) in a last small PR, `fix/play-test`, with anything else the play test finds.
- [ ] Ask the user before tagging 0.1.0-alpha.2.
