# Saves between emulators: implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Copy a game's save to other emulators of the same console, one time or after each session.

**Architecture:** `core/share` decides (families, what changed, questions) and copies through `EmulatorSync.glance`, `SaveCollector` and `PullRunner`. Two-way sync and backup learn that a family's saves are one line in RomM. `app/work/ShareSavesWorker` runs it after a close. A new panel page and one question screen show it.

**Tech stack:** Kotlin, sigil 2.0.0, WorkManager, Compose.

**Spec:** `docs/superpowers/specs/2026-12-31-same-saves-design.md`

## Global constraints

- One helper session reaches one emulator's folder. Never open one for two packages.
- Every write goes through `PullRunner` and its safety copies, and asks first if the emulator runs.
- No new helper request, so `HelperProtocol.VERSION` stays.
- Off by default. Player text and docs: ASD-STE100, humanizer.

## Review focus

1. The app is killed between two targets: the next run finishes the copy and does not ask (Task 2).
2. A PlayStation card holds saves of other games: they stay (Task 1, device test).
3. Sigil gives another hash for the same save in another layout: no endless uploads or copies (Tasks 1 and 3, hashes are kept for each emulator).
4. The player turns the switch off: an older save in RomM does not replace the one on the device (Task 3).
5. The player starts the second emulator during the copy: nothing is written, and it gets the save later (Task 2).

## Task 1: families and one copy

**Files:** create `core/share/SaveFamilies.kt`, `core/share/SaveExchange.kt`; modify `core/sync/PullRunner.kt`; tests `SaveFamiliesTest`, `SaveExchangeTest`, `SaveFamiliesDeviceTest`.

```kotlin
object SaveFamilies {
    fun layoutsWith(layout: String, platform: String): Set<String>          // always holds layout
    fun canExchange(a: String, b: String, platform: String): Boolean
}
class SharedUnit(val file: File, val name: String, val hash: String)
suspend fun PullRunner.restoreUnit(pass: PullPass, target: GameTarget, unit: SharedUnit, located: List<String>): PullOutcome
interface ShareTools { suspend fun <T> with(pkg: String, block: suspend (ShareSide) -> T): T }   // one session
class SaveExchange(tools: ShareTools, tempDir: File) {
    suspend fun copy(gamePath: String, from: String, to: List<String>): Map<String, CopyOutcome>
}
```

- [ ] Failing tests: `eachFamilyIsForItsConsole`, `aLayoutIsAlwaysInItsOwnFamily`, `copiesTheSaveAndKeepsTheOldOne`, `aRunningTargetIsLeftAlone`, `aRunningSourceIsLeftAlone`, `aTargetThatFailsDoesNotStopTheOthers`, `withoutASaveThereIsNothingToCopy`.
- [ ] Implement, run `./gradlew :core:test --tests '*share*'`. Expected: PASS.
- [ ] `SaveFamiliesDeviceTest`: for each pair, restore a synthetic save to A, collect, restore to B, collect, and compare the units. Do the reverse too. For PlayStation, B's card also holds another game's save, which stays. Remove a pair that fails from the list, the spec and the docs.
- [ ] Commit `feat: copy a save to another emulator`.

## Task 2: games kept the same

**Files:** create `core/share/SameSaves.kt` (settings), `core/share/ShareRecords.kt`, `core/share/ShareDecision.kt`, `core/share/SaveSharer.kt`; modify `Settings.kt`; tests for each.

```kotlin
@Serializable data class SameSaves(val all: Boolean = false, val games: Map<String, Boolean> = emptyMap()) { fun keeps(path: String): Boolean }
@Serializable data class ShareRecords(val games: Map<String, SharedSave> = emptyMap(), val questions: Map<String, ShareQuestion> = emptyMap())
sealed interface ShareStep { Nothing; data class Copy(val from: String, val to: List<String>); data class Ask(val choices: List<String>) }
fun decideShare(now: Map<String, String?>, before: Map<String, String>): ShareStep
class SaveSharer { suspend fun after(pkg: String); suspend fun all(); suspend fun answer(path: String, pkg: String) }
```

- [ ] Failing tests: one for each line of the spec's table, and `aSaveWhoseFilesAreUnchangedIsNotCollected`, `aCopyThatStoppedGoesOnWithoutAQuestion`, `anOpenEmulatorGetsItLater`, `anAnswerForASaveThatChangedSinceIsAskedAgain`.
- [ ] Implement, run, commit `feat: keep a game's saves the same`.

## Task 3: one save in RomM

**Files:** modify `TwoWayPlanner.kt`, `TwoWaySync.kt`, `BackupRunner.kt`, `LaunchCheck.kt`, `Versions.kt`, `SyncRecords.kt`; tests in the matching files and `EmulatorSyncTest`.

- [ ] Failing tests: `anotherLayoutsNewerSaveComesDown`, `theSameSaveOfAnotherLayoutIsNotSentAgain` (both modes), `gamesNotKeptTheSameSeeTheirOwnLayoutOnly`, `turningItOffSendsTheDevicesSave`, `olderSavesOfTheFamilyCanBeRestored`.
- [ ] Implement, run all of `:core:test`. Expected: PASS. Commit `feat: keep one save in RomM for shared games`.

## Task 4: the work behind it

**Files:** create `app/work/ShareSavesWorker.kt`; modify `SyncGraph.kt`, `SyncStatusService.kt`, `PeriodicCheckWorker.kt`.

- [ ] The worker takes the locks of the game's emulators, needs no network, and starts when a watched emulator closes, when a switch goes on, and every 6 hours.
- [ ] Device test with `fake-emulator`: `aCloseGivesTheSaveToTheOtherEmulator`. Commit `feat: share saves after a game closes`.

## Task 5: the screens

**Files:** create `ui/status/UsePage.kt`, `ui/share/WhichSavesScreen.kt`, view models; modify `GamePanel.kt`, `PanelKeys.kt`, `PanelState.kt`, `Gamepad.kt`, `StatusRows.kt`, `EmulatorsScreen.kt`, `AppScreens.kt`, `strings.xml`.

- [ ] Failing device tests at both sizes: `r1OpensThePage`, `aSelectsAndXCopies`, `theBottomScreenShowsThePage`, `aSharedGameIsOneRow`, `theQuestionSelectsTheLastPlayed`, `decideLaterKeepsTheQuestion`.
- [ ] Implement from the mockups, look at screenshots, commit `feat: show where a save can be used`.

## Task 6: documents and checks

- [ ] `docs/how-it-works.md`, `docs/emulators.md`, `README.md`, `CHANGELOG.md`. Run every check of `check-android.sh all`, `check-base.sh all` and the device suite.
