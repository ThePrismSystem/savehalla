# SaveHalla Phase 2 (two-way sync) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Two-way sync: newer saves and save states in RomM come back to the device, conflicts go to the player, and a watched emulator is held as it starts until RomM has been asked.

**Architecture:** Same two modules as Phase 1. `core` gains the two-way decision (the RomM kit's three-way rule), safety copies, the pull runner, the launch gate the helper uses to hold a starting emulator, and the launch check the app runs while it is held. The helper gains writes, removes, holds and the overlay grant. `app` gains sigil restore, the conflict choice, the launch popup (an overlay window over the held emulator), and the mode setting.

**Tech Stack:** As Phase 1 (Kotlin 2.4.21, AGP 9.5.3, Compose with Material 3, kotlinx.serialization, coroutines, OkHttp 5.5.1, WorkManager, libsu, argosy-sigil 2.0.0).

**Spec:** `docs/superpowers/specs/2026-12-22-savehalla-design.md`, including "Spike results". Phase 1 plan for conventions: `docs/superpowers/plans/2026-12-22-savehalla-phase1-backup.md`.

Path shorthands as Phase 1: `core/`, `coreTest/`, `coreIt/`, `app/`, `appTest/`, `appDevice/`. Gradle commands run in `android/`.

## Global Constraints

- Every Phase 1 global constraint still holds (IDs, checks, coverage, commits, text rules, colours, tiny synthetic test data, RomM 5.5.2).
- Two-way sync uploads and pulls slot `autosave`. Backup-only keeps the slot named after the device and never writes to the device.
- Nothing on the device is replaced without a safety copy first: the replaced files go to `filesDir/safety/` and are kept 30 days.
- Pulled saves are only those whose `emulator` is the definition's layout ID, downloaded without `core` so the body is the unit SaveHalla's sigil restores. States come down only to the same emulator.
- Downloads send `device_id`, so RomM records that this device holds the save and a later upload isn't refused with 409.
- The helper writes only inside the folders `PathPolicy` allows (watched emulators' private and `Android/data` folders). Save folders in shared storage are written by the app itself, the way Phase 1 reads them (`RootPaths.needsRoot`).
- Holds happen only in two-way mode, only for watched emulators. The helper resumes a hold by itself when the app hasn't acknowledged it within 3 s, and always at 60 s. Any failure resumes the emulator; the game never waits on a crash.
- New UI text is exactly the Copy section's strings, after Impeccable's clarify pass and the full humanizer pass, in `android/app/src/main/res/values/strings.xml`.

## Review Focus

1. The app crashes, is killed, or never answers while an emulator is held: the helper resumes it within 3 s of the hold (60 s once acknowledged). Test: Task 3, `resumesWhenTheAppDoesNotAnswer` and `resumesAtTheHoldLimit`.
2. A pull fails halfway (helper gone, disk full, sigil refuses): the device keeps its save or gets the safety copy back, the record is unchanged, and the game shows the error. Test: Task 6, `failedRestoreKeepsTheRecordAndTheSafetyCopy`.
3. The periodic check finds a newer save in RomM while the emulator is running: it doesn't pull under a running emulator; the pull waits for the next close or launch. Test: Task 7, `periodicCheckSkipsRunningEmulators`.
4. Both sides changed, or RomM answers 409 to an upload: nothing is overwritten on either side and the game needs an answer. Test: Task 7, `bothChangedNeedsAnAnswer` and `uploadRefusedWith409NeedsAnAnswer`.
5. RomM is slow or unreachable during the launch check: the emulator resumes within the 2 s budget with the device's save, and a later run notices RomM was newer. Test: Task 9, `slowRommResumesWithinTheBudget`.

---

### Task 1: Two-way mode and the shared slot

**Files:**

- Modify: `core/settings/Settings.kt`, `core/backup/BackupRunner.kt`
- Test: `coreTest/settings/SettingsTest.kt`, `coreTest/backup/BackupRunnerTest.kt`

**Interfaces:**

- Produces: `enum class SyncMode { BACKUP_ONLY, TWO_WAY }`; `Settings.mode: SyncMode = SyncMode.BACKUP_ONLY`; `fun Settings.uploadSlot(): String?` (`SHARED_SLOT` in two-way, else `deviceName`); `fun Settings.pullsFor(pkg: String): Boolean` (`backsUp(pkg) && mode == TWO_WAY`); `Settings.SHARED_SLOT = "autosave"`.

- [ ] **Step 1: Write the failing tests**

`SettingsTest`: `backupOnlyUploadsToTheDeviceSlot`, `twoWayUploadsToAutosave`, `pullsOnlyInTwoWayForWatchedEmulators`.
`BackupRunnerTest`: `twoWayUploadsToAutosave` (settings with `mode = TWO_WAY`: the upload's slot is `autosave`).

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*SettingsTest' --tests '*BackupRunnerTest'`
Expected: FAIL (no `mode`).

- [ ] **Step 3: Implement** (BackupRunner takes the slot from `uploadSlot()`.)

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(settings): add two-way mode and the shared autosave slot`

---

### Task 2: Helper writes

**Files:**

- Modify: `core/helper/HelperMessages.kt`, `core/helper/HelperRequestHandler.kt`, `core/sync/EmulatorSync.kt` (`SaveRootAccess`), `core/sync/LocalRootAccess.kt`, `core/sync/RoutedRootAccess.kt`, `app/helper/HelperRootAccess.kt`, `app/files/RootFileAccess.kt`, `app/helper/HelperMain.kt`
- Create: `core/helper/FileOwnership.kt`, `app/helper/OsFileOwnership.kt`
- Test: `coreTest/helper/HelperRequestHandlerTest.kt`, `coreTest/sync/LocalRootAccessTest.kt`, `coreTest/sync/RoutedRootAccessTest.kt`, `appDevice/helper/HelperDeviceTest.kt`

**Interfaces:**

- Produces:
  - Requests `WriteFile(id, path, offset: Long, last: Boolean)` with the bytes as the frame payload, and `RemoveFile(id, path)`; both answer `Ok` or `Failure`.
  - `interface FileOwnership { fun likeFile(model: File, target: File); fun likeFolder(folder: File, target: File) }`: give `target` the owner, group, mode and SELinux label of `model`, or for a new file or folder those of the folder it was made in (files get the folder's mode without execute bits).
  - `SaveRootAccess` gains `suspend fun write(path: String, from: File)` and `suspend fun remove(path: String)`.
  - `RootFileAccess.write` and `remove` (sigil's `SigilFileAccess`) go through the helper.

Handler rules: `offset == 0` starts `<path>.savehalla-part` (made with its folders as needed); a later part must start where the part file ends, else `BAD_REQUEST`; `last` renames the part over `<path>`, then applies `likeFile` (target existed) or `likeFolder`. Folders made on the way get `likeFolder` of their parent. Paths go through `PathPolicy.check`, and the part file must pass it too.

- [ ] **Step 1: Write the failing tests**

`HelperRequestHandlerTest`: `writeReplacesAFileWhole`, `writeInPartsFinishesOnTheLast`, `unfinishedWriteLeavesTheFileAlone`, `partOutOfOrderIsRefused`, `writeKeepsTheOldFilesOwner` (fake `FileOwnership` records `likeFile`), `newFileAndFoldersTakeTheirFoldersOwner`, `writeOutsideAllowedFoldersIsRefused`, `removeDeletesAFile`, `removeOfAMissingFileIsNotFound`.
`LocalRootAccessTest`: `writesAndRemovesAFile`. `RoutedRootAccessTest`: both tests also route `write` and `remove`.
`HelperDeviceTest`: `writtenFileKeepsTheEmulatorsOwnerAndLabel` (write into the stand-in emulator's `Android/data` folder; `Os.stat` uid equals the stand-in's, `security.selinux` equals its folder's).

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*HelperRequestHandlerTest' --tests '*RootAccessTest'`
Expected: FAIL.

- [ ] **Step 3: Implement** (`OsFileOwnership` with `android.system.Os` `stat`, `chown`, `chmod`, `getxattr` and `setxattr` of `security.selinux`.)

- [ ] **Step 4: Run them to see them pass** (same command, then `scripts/check-android.sh device` for the device test). Expected: PASS.

- [ ] **Step 5: Commit** `feat(helper): write and remove files with the emulator's owner`

---

### Task 3: Holding an emulator as it starts

**Files:**

- Modify: `core/helper/HelperMessages.kt`, `core/watch/EventLogParser.kt`, `core/helper/HelperRequestHandler.kt`, `app/helper/HelperServer.kt`, `app/helper/AppWaker.kt`, `app/helper/HelperClient.kt`
- Create: `core/watch/LaunchGate.kt`, `app/helper/Signals.kt`
- Test: `coreTest/watch/EventLogParserTest.kt`, `coreTest/watch/LaunchGateTest.kt`, `appDevice/helper/HelperHoldDeviceTest.kt`

**Interfaces:**

- Produces:
  - `EventType` gains `BOUND` (`am_proc_bound` `[user,pid,process]`, main process only: no `:` in the name), `CREATED` (`wm_create_activity` or `am_create_activity`, `[user,token,task,component,...]`; the package is the component's, the pid the parser last saw start for it), `HELD` and `RELEASED`.
  - `Watch` gains `hold: List<String> = emptyList()`. Requests `Ack(id, pkg, pid)` and `Resume(id, pkg, pid)` answer `Ok`.
  - `class LaunchGate(answerMs: Long = 3_000, limitMs: Long = 60_000)`: `fun onEvent(event: HelperEvent, hold: Set<String>, closed: Set<String>): Hold?` (a `BOUND` of a hold package, or a `CREATED` of a hold package in `closed`; never two holds on one pid); `fun ack(pkg: String, pid: Int)`; `fun release(pkg: String, pid: Int): Hold?`; `fun due(nowMs: Long): List<Hold>` (unacknowledged after `answerMs`, any after `limitMs`; each is removed); `data class Hold(val pkg: String, val pid: Int, val atMs: Long, val acked: Boolean = false)`.
  - The helper pauses with `Os.kill(pid, SIGSTOP)` before telling anyone, pushes `HELD` to clients, wakes the app with the hold's package and pid when no client watches it, resumes with `SIGCONT` on `Resume` or when `due`, and pushes `RELEASED`. It checks `due` every 250 ms. A package the helper's close detector closed is in `closed` until its next `BOUND` or `CREATED`.

- [ ] **Step 1: Write the failing tests**

`EventLogParserTest`: `boundLineIsABoundEvent`, `boundOfASubprocessIsIgnored`, `createdActivityNamesItsPackageAndPid` (lines copied from the spike's API 33 log into `eventlog/api33.txt`, and an API 30 form).
`LaunchGateTest`: `holdsAColdStart`, `holdsAWarmStartAfterAClose`, `doesNotHoldAnEmulatorThatIsOpen`, `doesNotHoldUnlessAsked`, `resumesWhenTheAppDoesNotAnswer`, `ackKeepsTheHoldUntilTheLimit`, `resumesAtTheHoldLimit`, `releaseEndsTheHold`, `onePidIsHeldOnce`.
`HelperHoldDeviceTest`: `coldStartIsHeldUntilResumed` (stand-in emulator started with `am start`; `/proc/<pid>/stat` state is `T` until `Resume`, then not `T`), `unansweredHoldResumesByItself` (no `Ack`: running again within 4 s).

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*EventLogParserTest' --tests '*LaunchGateTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass** (same command, then `scripts/check-android.sh device`). Expected: PASS.

- [ ] **Step 5: Commit** `feat(helper): hold a watched emulator as it starts`

---

### Task 4: RomM client for two-way sync

**Files:**

- Modify: `core/romm/RommClient.kt`, `core/romm/RommModels.kt`, `core/romm/RommDtos.kt`
- Test: `coreTest/romm/RommClientTest.kt`, `coreIt/romm/RommClientIT.kt` (the integration source set's existing test file)

**Interfaces:**

- Produces:
  - `RommSave` gains `romId: Int`, `emulator: String?`, `originDeviceId: String?`; `RommState` gains `romId: Int`, `contentHash: String?`, `emulator: String?`, `originDeviceId: String?`.
  - `suspend fun saves(romIds: List<Int>, slot: String): List<RommSave>` (repeated `rom_ids`, at most 100 a request); `suspend fun states(romIds: List<Int>): List<RommState>` (same paging).
  - `suspend fun downloadSave(id: Int, deviceId: String, into: File)` and `suspend fun downloadState(id: Int, deviceId: String, into: File)` (`GET /api/saves/{id}/content` or `/api/states/{id}/content` with `device_id`, no `core`).
  - `SaveUpload.overwrite: Boolean = false`, sent as `overwrite`. A 409 is `RommException.Conflict`.

- [ ] **Step 1: Write the failing tests**

`RommClientTest` (MockWebServer): `listsSavesOfManyGamesInPages` (250 IDs: three requests), `listsStates`, `downloadSendsTheDevice`, `downloadUnauthorizedThrows`, `uploadCanOverwrite`, `uploadConflictIs409`.
`RommClientIT` (RomM 5.5.2): `savedOnOneDeviceDownloadsOnAnother` (two devices; the second lists `autosave` and downloads the same bytes), `uploadOverProgressNotSeenIs409`, `downloadThenUploadIsAccepted`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*RommClientTest'`; `scripts/check-android.sh integration`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass** (same commands). Expected: PASS.

- [ ] **Step 5: Commit** `feat(romm): list, download and overwrite saves for two-way sync`

---

### Task 5: Two-way decisions

**Files:**

- Create: `core/sync/SyncDecision.kt`, `core/sync/TwoWayPlanner.kt`
- Test: `coreTest/sync/SyncDecisionTest.kt`, `coreTest/sync/TwoWayPlannerTest.kt`

**Interfaces:**

- Consumes: `GameTarget`, `GameRecord`, `SyncRecords` (Phase 1); `RommSave`, `RommState` (Task 4).
- Produces:
  - `enum class SyncAction { NOTHING, UPLOAD, DOWNLOAD, CONFLICT }`; `object SyncDecision { fun decide(local: String?, remote: String?, synced: String?): SyncAction }`, the RomM kit's rule:

```kotlin
when {
    local == remote -> NOTHING
    local == null -> DOWNLOAD
    remote == null -> UPLOAD
    synced == local -> DOWNLOAD
    synced == remote -> UPLOAD
    else -> CONFLICT
}
```

  - `data class RemoteView(val saves: Map<Int, RommSave>, val states: Map<Int, Map<Int, RommState>>)` with `companion fun of(saves: List<RommSave>, states: List<RommState>, layout: String, stateSlot: (RommState) -> Int?)`: per ROM the newest save whose `emulator` is `layout`, and per ROM and slot the newest such state.
  - `data class GameDecision(val target: GameTarget, val save: SyncAction, val remoteSave: RommSave?, val states: Map<Int, Pair<SyncAction, RommState?>>)`.
  - `object TwoWayPlanner { fun decide(targets: List<GameTarget>, localHash: (GameTarget) -> String?, localStates: (GameTarget) -> Map<Int, String>, records: SyncRecords, remote: RemoteView): List<GameDecision> }`: `synced` is the record's `contentHash` and `stateHashes`; a game RomM and the device both lack is left out.

- [ ] **Step 1: Write the failing tests**

`SyncDecisionTest`: one test per row of the rule plus `bothNullIsNothing`.
`TwoWayPlannerTest`: `newerInRommIsADownload`, `changedHereIsAnUpload`, `bothChangedIsAConflict`, `sameOnBothSidesIsNothing`, `saveFromAnotherEmulatorIsIgnored`, `newestOfSeveralCounts`, `stateSlotsAreDecidedOneByOne`, `stateFromAnotherEmulatorIsIgnored`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*SyncDecisionTest' --tests '*TwoWayPlannerTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(sync): decide uploads, downloads and conflicts both ways`

---

### Task 6: Safety copies and pulling

**Files:**

- Create: `core/sync/SafetyCopies.kt`, `core/sync/SaveRestorer.kt`, `core/sync/PullRunner.kt`, `app/sigil/SigilSaveRestorer.kt`
- Test: `coreTest/sync/SafetyCopiesTest.kt`, `coreTest/sync/PullRunnerTest.kt`, `appDevice/sigil/SigilAdapterDeviceTest.kt`

**Interfaces:**

- Consumes: `SaveRootAccess` with writes (Task 2); `RommClient.downloadSave`, `downloadState` (Task 4); `GameDecision` (Task 5); `EmulatorRun`, `SyncRecords`, `withGame` (Phase 1).
- Produces:
  - `class SafetyCopies(dir: File, now: () -> Long, keepMs: Long = 30 days)`: `suspend fun keep(game: String, paths: List<String>, copy: suspend (String, File) -> Unit): File?` (null when `paths` is empty; else a folder `<millis>-<sha256 of game, 12 chars>` holding each file at its relative path plus `manifest.json` with the game and paths); `fun prune()`.
  - `interface SaveRestorer { fun restore(request: RestoreRequest, unit: File): RestoreResult }`; `data class RestoreRequest(val collect: CollectRequest, val overwriteLocal: Boolean)`; `sealed interface RestoreResult { data class Restored(val contentHash: String, val state: ByteArray?); data object Conflict; data class Refused(val code: String, val problem: String?) }`.
  - `class PullRunner(client: RommClient, restorer: SaveRestorer, safety: SafetyCopies, records: JsonFileStore<SyncRecords>, settings: () -> Settings, tempDir: File)` with `suspend fun pullSave(run: EmulatorRun, decision: GameDecision, located: List<String>, access: SaveRootAccess, overwriteLocal: Boolean): PullOutcome` and `suspend fun pullState(run: EmulatorRun, decision: GameDecision, slot: Int, path: String, access: SaveRootAccess): PullOutcome`; `sealed interface PullOutcome { data object Pulled; data object Conflict; data class Failed(val reason: String); data object SignedOut; data class Retry(val reason: String) }`.

Rules: download first (a failure changes nothing), then the safety copy of every located file, then restore. `Restored` stores the new `contentHash`, sigil state and a fresh snapshot of the located files in the record; `Conflict` (sigil saw the device's save change since the last sync and `overwriteLocal` is false) changes nothing; `Refused` sets `lastError`. A state is written to its slot's path with `access.write` after a safety copy of the old file, and its SHA-256 goes into `stateHashes`.

- [ ] **Step 1: Write the failing tests**

`SafetyCopiesTest`: `copiesFilesWithTheirPaths`, `nothingToCopyIsNull`, `prunesAfterThirtyDays`.
`PullRunnerTest` (fakes): `pullsANewerSaveAfterASafetyCopy`, `conflictFromSigilChangesNothing`, `failedRestoreKeepsTheRecordAndTheSafetyCopy`, `failedDownloadChangesNothing`, `pullsAStateIntoItsSlot`, `unauthorizedSignsOut`, `unreachableAsksForRetry`.
`SigilAdapterDeviceTest`: `collectedUnitRestoresTheSameFiles` (collect the stand-in's save, change it, restore the unit with `overwriteLocal`, the file matches the first copy).

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*SafetyCopiesTest' --tests '*PullRunnerTest'`
Expected: FAIL.

- [ ] **Step 3: Implement** (`SigilSaveRestorer` calls `Sigil.restoreFrom` with the same arguments `SigilSaveCollector` passes to `collectTo`, plus `overwriteLocal`; `SigilException.CONFLICT` is `Conflict`.)

- [ ] **Step 4: Run them to see them pass** (same command, then `scripts/check-android.sh device`). Expected: PASS.

- [ ] **Step 5: Commit** `feat(sync): pull newer saves after keeping a safety copy`

---

### Task 7: Two-way runs and answers

**Files:**

- Modify: `core/sync/EmulatorSync.kt`, `core/backup/BackupRunner.kt`, `core/backup/SyncRecords.kt`, `core/status/StatusModel.kt`, `app/work/SyncEmulatorWorker.kt`, `app/work/PeriodicCheckWorker.kt`, `app/work/SyncGraph.kt`
- Create: `core/sync/Conflicts.kt`
- Test: `coreTest/sync/EmulatorSyncTest.kt`, `coreTest/sync/ConflictsTest.kt`, `coreTest/status/StatusModelTest.kt`

**Interfaces:**

- Consumes: Tasks 1, 4, 5, 6.
- Produces:
  - `SyncRecords.conflicts: Map<String, Conflict>` keyed by local game path; `@Serializable data class Conflict(val romId: Int, val pkg: String, val slot: Int?, val remoteId: Int, val remoteUpdatedAt: String, val remoteDevice: String?, val localChangedAtMs: Long)` (`slot` null for the save, else a state slot).
  - `enum class Choice { KEEP_ROMM, KEEP_DEVICE }`; `object Conflicts { fun answer(records: SyncRecords, path: String, choice: Choice): SyncRecords }` stores the choice in `SyncRecords.answers: Map<String, Choice>` and removes the conflict.
  - `EmulatorSync.sync(pkg, access, runner, puller, running: Set<String>)`: in two-way mode, after the quiet wait, lists RomM's `autosave` saves and states for the matched games, decides with `TwoWayPlanner`, then uploads (`UPLOAD`), pulls (`DOWNLOAD`, only when `pkg !in running`), and records `CONFLICT`s. An answer for a game turns its conflict into a pull with `overwriteLocal` (`KEEP_ROMM`) or an upload with `overwrite` (`KEEP_DEVICE`), then is cleared. A 409 on upload records a conflict.
  - `StatusInput.needsAnswer` counts conflicts as well as "Which game is this?".
  - The periodic check syncs, in two-way mode, every watched emulator that isn't running.

- [ ] **Step 1: Write the failing tests**

`EmulatorSyncTest`: `twoWayPullsANewerSaveForAClosedEmulator`, `twoWayUploadsALocalChangeToAutosave`, `bothChangedNeedsAnAnswer`, `uploadRefusedWith409NeedsAnAnswer`, `keepRommsPullsOverTheDevice`, `keepDevicesUploadsWithOverwrite`, `backupOnlyNeverPulls`, `periodicCheckSkipsRunningEmulators`.
`ConflictsTest`: `answerClearsTheConflictAndKeepsTheChoice`, `answerForAnUnknownGameChangesNothing`.
`StatusModelTest`: `conflictsCountAsNeedingAnAnswer`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*EmulatorSyncTest' --tests '*ConflictsTest' --tests '*StatusModelTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(sync): sync both ways on close and on the periodic check`

---

### Task 8: The conflict choice

**Files:**

- Create: `app/ui/conflict/ConflictScreen.kt`, `app/ui/conflict/ConflictViewModel.kt`
- Modify: `app/ui/shell/Destination.kt`, `app/ui/AppScreens.kt`, `app/ui/status/StatusScreen.kt`, `app/ui/status/StatusViewModel.kt`, `app/service/Notifier.kt`, `android/app/src/main/res/values/strings.xml`
- Test: `appDevice/ui/ScreensDeviceTest.kt`

**Interfaces:**

- Consumes: `Conflict`, `Conflicts.answer`, `Choice` (Task 7).
- Produces: route `conflict/{path}`; a full-screen choice with the two slots side by side (this device: when it changed; RomM: when and on which device), buttons A "Keep RomM's", B "Keep this device's", X "Decide later". An answer stores the choice and enqueues that emulator's sync. Status rows for conflicts open it; the attention notification counts conflicts.

- [ ] **Step 1: Write the failing tests**

`ScreensDeviceTest`: `conflictShowsBothSides`, `keepRommsStoresTheChoiceAndQueuesASync`, `decideLaterLeavesTheConflict`, `conflictRowOpensTheChoice`.

- [ ] **Step 2: Run them to see them fail**

Run: `scripts/check-android.sh device`
Expected: FAIL.

- [ ] **Step 3: Implement** (Memory card tokens; amber only on the "needs an answer" marker; gamepad and touch.)

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(ui): ask which save to keep when both changed`

---

### Task 9: The launch check

**Files:**

- Create: `core/launch/LaunchCheck.kt`
- Modify: `app/service/SyncStatusService.kt`, `app/work/WakeReceiver.kt`, `app/work/SyncGraph.kt`
- Test: `coreTest/launch/LaunchCheckTest.kt`

**Interfaces:**

- Consumes: `RommClient.saves`, `states` (Task 4); `TwoWayPlanner`, `RemoteView` (Task 5); `SyncRecords`, matched targets (Phase 1).
- Produces:
  - `class LaunchCheck(client: RommClient, records: () -> SyncRecords, targets: suspend (pkg: String) -> List<GameTarget>, localChanged: suspend (pkg: String) -> Set<String>, clock: SyncClock, budgetMs: Long = 2_000)` with `suspend fun check(pkg: String, layout: String): LaunchDecision`; `sealed interface LaunchDecision { data object Resume; data class Offer(val games: List<LaunchOffer>) }`; `data class LaunchOffer(val target: GameTarget, val remote: RommSave, val conflict: Boolean)`.
  - Rule: compare RomM's newest `autosave` save per matched game with the record (`localChanged` gives the paths whose files changed since their record, from one walk of the save root); a newer save in RomM is an offer, and a conflict when the device's also changed; past `budgetMs` the answer is `Resume`, and the next sync notices the difference.
  - On `HELD` (from the session's events, or the wake broadcast with `pkg` and `pid`), the service runs `check`: `Resume` sends `Resume`; `Offer` sends `Ack`, then shows the popup (Task 10).

- [ ] **Step 1: Write the failing tests**

`LaunchCheckTest` (virtual clock): `nothingNewerResumes`, `newerInRommIsOffered`, `changedOnBothSidesIsAnOfferedConflict`, `slowRommResumesWithinTheBudget`, `unreachableRommResumes`, `onlyThatEmulatorsGamesAreChecked`, `oneRequestPerHundredGames`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*LaunchCheckTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(launch): check RomM while a starting emulator is held`

---

### Task 10: The launch popup

**Files:**

- Create: `app/launch/LaunchPopup.kt` (overlay window hosting Compose), `app/ui/launch/LaunchPopupContent.kt`
- Modify: `core/helper/HelperMessages.kt` (`AllowOverlay`), `core/helper/HelperRequestHandler.kt`, `app/helper/HelperServer.kt`, `app/service/SyncStatusService.kt`, `android/app/src/main/AndroidManifest.xml` (`SYSTEM_ALERT_WINDOW`), `android/app/src/main/res/values/strings.xml`
- Test: `coreTest/helper/HelperRequestHandlerTest.kt`, `appDevice/launch/LaunchPopupDeviceTest.kt`

**Interfaces:**

- Consumes: `LaunchOffer` (Task 9); `PullRunner` (Task 6); `Resume` (Task 3).
- Produces:
  - Request `AllowOverlay(id)`: the helper runs `appops set <this app's package> SYSTEM_ALERT_WINDOW allow` for the app's own package only, and the app sends it once per helper session.
  - `class LaunchPopup(context: Context)` with `fun show(offer: LaunchDecision.Offer, onAnswer: (Boolean) -> Unit)` and `fun dismiss()`: a `TYPE_APPLICATION_OVERLAY` window that takes focus, the two slots side by side per game, A "Use RomM's" and B "Keep this one"; touch works too. A pulls every offered game that isn't a conflict, and conflicts with `overwriteLocal`, then resumes; B resumes and stores `KEEP_DEVICE` for each offered game.
  - When the helper resumes on its own (`RELEASED` without an answer), the popup closes and the offers become conflicts on the status screen.

- [ ] **Step 1: Write the failing tests**

`HelperRequestHandlerTest`: `allowOverlayOnlyNamesThisApp` (the handler calls its injected `allowOverlay(pkg)` with the app's package and no other).
`LaunchPopupDeviceTest`: `popupTakesGamepadInputOverAHeldEmulator` (stand-in held, popup shown, `KEYCODE_BUTTON_A` injected with gamepad source: the offered save is restored and the stand-in runs again), `bKeepsThisDevicesSave`, `helperReleaseClosesThePopup`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*HelperRequestHandlerTest'`; `scripts/check-android.sh device`
Expected: FAIL.

- [ ] **Step 3: Implement** (Compose in an overlay needs a `LifecycleOwner` and `SavedStateRegistryOwner` set on the view tree.)

- [ ] **Step 4: Run them to see them pass** (same commands). Expected: PASS.

- [ ] **Step 5: Commit** `feat(launch): offer RomM's newer save over the starting emulator`

---

### Task 11: Choosing the mode

**Files:**

- Modify: `app/ui/settings/SettingsScreen.kt`, `app/ui/settings/SettingsViewModel.kt`, `app/ui/setup/StartStep.kt`, `app/ui/setup/SetupViewModel.kt`, `app/helper/HelperClient.kt` (sends `hold` in `Watch` when two-way), `android/app/src/main/res/values/strings.xml`
- Test: `appDevice/ui/ScreensDeviceTest.kt`, `appDevice/ui/SetupDeviceTest.kt`

**Interfaces:**

- Consumes: `SyncMode`, `Settings.pullsFor` (Task 1).
- Produces: a "Sync mode" row in Settings and a mode choice on the setup's last step, both "Back up only" (default) and "Two-way sync"; switching to two-way re-sends `Watch` with `hold` set to the watched packages.

- [ ] **Step 1: Write the failing tests**

`ScreensDeviceTest`: `settingsSwitchesToTwoWay`. `SetupDeviceTest`: `setupStartsInTheChosenMode`.

- [ ] **Step 2: Run them to see them fail**

Run: `scripts/check-android.sh device`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(ui): choose between backing up and two-way sync`

---

### Task 12: End to end, and the docs

**Files:**

- Modify: `appDevice/e2e/EndToEndDeviceTest.kt`, `appDevice/e2e/RommAdmin.kt`, `README.md`, `docs/how-it-works.md`
- Test: `appDevice/e2e/EndToEndDeviceTest.kt`

- [ ] **Step 1: Write the failing test**

`EndToEndDeviceTest.twoWayOffersRommsNewerSaveAtLaunch`: two-way mode; `RommAdmin` uploads a newer save for the stand-in's game to `autosave` as another device; starting the stand-in holds it; the popup shows; `KEYCODE_BUTTON_A`; the stand-in's save file now has RomM's bytes, a safety copy holds the old ones, and the stand-in runs. Then the stand-in writes a change and closes: RomM's `autosave` gets it.

- [ ] **Step 2: Run it to see it fail**

Run: `scripts/check-android.sh device`
Expected: FAIL.

- [ ] **Step 3: Implement what the test finds missing; write the docs** (README status and two-way sync; `docs/how-it-works.md`: the hold, the launch check, safety copies, conflicts; through the humanizer in file mode).

- [ ] **Step 4: Run all checks**

Run: `scripts/check-android.sh all`, `scripts/check-android.sh device`, `scripts/check-android.sh integration`, `scripts/check-base.sh all`, `scripts/check-shell.sh all`
Expected: all exit 0.

- [ ] **Step 5: Commit** `test: offer and pull a newer save end to end`

## Copy

New strings, after Impeccable's clarify pass and the full humanizer pass. Glossary as Phase 1, plus: "download" is the action of bringing a save from RomM; "keep" is the choice between two saves.

```xml
<!-- Settings and setup: mode -->
<string name="settings_mode">Sync mode</string>
<string name="mode_backup">Back up only</string>
<string name="mode_backup_detail">Saves go to RomM. Nothing on this device is replaced.</string>
<string name="mode_two_way">Two-way sync</string>
<string name="mode_two_way_detail">Saves go to RomM, and newer saves in RomM come back to this device. Games wait a moment at start while SaveHalla checks.</string>
<string name="setup_mode_title">How should SaveHalla sync?</string>

<!-- Conflict choice -->
<string name="conflict_title">Both saves changed</string>
<string name="conflict_body">%1$s changed on this device and in RomM since they last matched. Which one do you want to keep?</string>
<string name="conflict_state_body">Save state %2$d of %1$s changed on this device and in RomM since they last matched. Which one do you want to keep?</string>
<string name="conflict_changed_here">Changed %1$s</string>
<string name="conflict_changed_in_romm">Changed %1$s on %2$s</string>
<string name="conflict_changed_in_romm_unknown">Changed %1$s</string>
<string name="conflict_keep_romm">Keep RomM\'s</string>
<string name="conflict_keep_device">Keep this device\'s</string>
<string name="conflict_later">Decide later</string>
<string name="conflict_note">The save you don\'t keep isn\'t lost. SaveHalla keeps a copy for 30 days, and RomM keeps older versions.</string>
<string name="status_row_conflict">Both changed</string>

<!-- Launch popup -->
<string name="launch_title">RomM has a newer save</string>
<plurals name="launch_title_many">
    <item quantity="one">RomM has a newer save</item>
    <item quantity="other">RomM has newer saves for %1$d games</item>
</plurals>
<string name="launch_from">Saved %1$s on %2$s</string>
<string name="launch_use_romm">Use RomM\'s</string>
<string name="launch_keep_here">Keep this one</string>
<string name="launch_conflict_note">This device\'s save changed too. Using RomM\'s keeps a copy of this one.</string>

<!-- Status and notifications -->
<string name="status_row_downloaded">Downloaded from RomM</string>
<string name="notify_newer_in_romm">RomM had a newer save for %1$s. It\'ll come down next time the game starts or closes.</string>
```
