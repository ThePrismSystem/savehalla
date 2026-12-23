# SaveHalla Phase 1 (backup) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A rooted Android app that uploads the saves and save states of the regular emulators to RomM when an emulator closes, in backup-only mode.

**Architecture:** Two Gradle modules. `core` is plain Kotlin on the JVM: emulator definitions, the helper's protocol and request handling, event parsing and close detection, the RomM client, sign-in, library scan, matching and the backup engine, all tested on the JVM, with integration tests against a RomM 5.5.2 container. `app` is the Android app: the root helper's entry point (run with `app_process` from the APK), the starters, the sigil adapter, WorkManager jobs, the foreground service and the Compose screens. The app talks to the helper over an abstract local socket that both ends check by UID.

**Tech Stack:** Kotlin 2.4.21, AGP 9.5.3, Jetpack Compose (BOM 2026.12.00) with Material 3, kotlinx.serialization 1.13.0, coroutines 1.11.0, OkHttp 5.5.1 (MockWebServer for tests), WorkManager 2.12.0, Navigation Compose 2.10.2, libsu 6.0.0, ZXing core 3.6.0, argosy-sigil 2.0.0 (Android AAR), ktlint, detekt 1.23.8, Kover 0.9.11.

**Spec:** `docs/superpowers/specs/2026-12-22-savehalla-design.md`. Product record: `PRODUCT.md`. Status screen brief: `.impeccable/surfaces/statusscreen.md`. Mockups: the "Save sync app: design directions" canvas, artboards "Chosen: Memory card", Settings and Which game.

Path shorthands used below: `core/` is `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`, `coreTest/` is `android/core/src/test/kotlin/io/github/theprismsystem/savehalla/core/`, `coreIt/` is `android/core/src/integrationTest/kotlin/io/github/theprismsystem/savehalla/core/`, `app/` is `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`, `appTest/` is `android/app/src/test/kotlin/io/github/theprismsystem/savehalla/`, `appDevice/` is `android/app/src/androidTest/kotlin/io/github/theprismsystem/savehalla/`. Gradle commands run in `android/`.

## Global Constraints

- Application ID and namespace `io.github.theprismsystem.savehalla`; app name "SaveHalla".
- minSdk 30, targetSdk 36, compileSdk as muninn (`release(37)`, minor API level 2), JDK 17 toolchain.
- Repository `ThePrismSystem/savehalla`, public, MIT. Scaffolded from `~/git/new-repo-templating` with the shell addon; Android setup copied from muninn.
- No code from GPL projects (Argosy, thor-script-manager, AynRamScript, SaveScript): facts only. Nothing from the maintainer's private projects.
- argosy-sigil 2.0.0 AAR used unmodified (MPL-2.0), checked by SHA-256 `b84640ac915fed1ddf648c93a24aed238fd9b6a292013718b1dde6e504357195`; its licence and THIRD_PARTY_LICENSES ship in the app's notices.
- Checks as muninn: ktlint, detekt (`buildUponDefaultConfig`), Android lint with warnings as errors, Kover `minBound(80)` excluding `@DeviceOnly`, `@Composable`, BuildConfig/R and the `ui` package; Codecov patch target 90%; gitleaks, zizmor, actionlint, typos, markdownlint, Conventional Commits, CodeQL (`actions`, `java-kotlin`), Scorecard, Renovate with a 7-day wait. Every CI job is a required check in `.github/repo-standards.json`.
- Commits are signed Conventional Commits, ≤72 characters, no emojis. Feature branch, PR, merge commit.
- The RomM token and server address never appear in logs, exceptions sent to logs, crash text or notifications. `Redact` (Task 7) wraps every log line that could carry them.
- The app never uploads before the player has signed in and pressed "Start backing up".
- Emulator tags sent to RomM are sigil layout IDs. Backup-only uploads use slot `<device name>`, where the device name is the one registered at sign-in.
- UI text is exactly the Copy section's strings, in `android/app/src/main/res/values/strings.xml`, with straight apostrophes and no em dashes. New text added during the build goes through the same clarify and humanizer pass before it is committed.
- Colours only from the Memory card tokens in Task 14. Amber `#FFC86B` only for "needs an answer". Everything reachable with a gamepad and with touch.
- Test data is tiny and synthetic (headers, single save files, a few KiB). No disc images, no real ROMs, no BIOS or keys in the repository or the test server.
- RomM 5.5.2 is the server the integration tests run against.

## Review Focus

1. An emulator still writing when it counts as closed (the process died with buffers still flushing, or it was backgrounded 30 s mid-save): the upload waits until the save root has gone 2 s without a change, and a change during the wait restarts it. Test: Task 12, `quietWaitRestartsWhenAFileChanges`.
2. RomM unreachable or failing (Wi-Fi off, server down, 5xx mid-upload): nothing is marked uploaded, the work retries with back-off, and the status says uploads are waiting. Test: Task 12, `failedUploadKeepsTheRecordAndAsksForRetry`.
3. The token rejected (401) during a run: every upload stops, the account is marked signed out, no retry loop, and the status asks to sign in again. Test: Task 12, `unauthorizedStopsTheRunAndMarksSignedOut`.
4. Paths with spaces and non-ASCII names (`Card A`, `Pokémon`), and paths that try to leave an allowed root (`..`, a symlink pointing out): the helper serves the first and refuses the second. Test: Task 3, `acceptsSpacesAndUnicode` and `rejectsSymlinkOutOfRoot`.
5. The app updated while an older helper is running: the version check in `Hello` fails, the app stops that helper and starts its own. Test: Task 6, `restartsAHelperFromAnotherVersion`.

---

### Task 1: Repository, checks and an app that builds

**Files:**

- Create (by `setup.sh`): the template's base and shell addon files in `~/git/savehalla`
- Create (from muninn, adapted): `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/gradle/libs.versions.toml`, `android/gradle/wrapper/*`, `android/gradlew`, `android/gradlew.bat`, `android/config/detekt.yml`, `android/app/lint.xml`, `scripts/check-android.sh`, `scripts/release-version.sh`, `.github/workflows/android.yml`, `.github/workflows/release.yml`, `codecov.yml`
- Create: `android/app/build.gradle.kts`, `android/core/build.gradle.kts`, `app/MainActivity.kt`, `app/DeviceOnly.kt`, `core/Version.kt`, `coreTest/VersionTest.kt`
- Create: `docs/superpowers/specs/2026-12-22-savehalla-design.md` (moved from the design folder), `docs/superpowers/plans/2026-12-22-savehalla-phase1-backup.md` (this file), `PRODUCT.md`, `.impeccable/surfaces/statusscreen.md`
- Modify: `.github/repo-standards.json`, `.github/workflows/codeql.yml`, `README.md`, `.gitignore`, `renovate.json`, `_typos.toml`

**Interfaces:**

- Produces: modules `:app` and `:core`; `@DeviceOnly` annotation (`app/DeviceOnly.kt`, `@Retention(BINARY)`, targets class and function) that Kover excludes; `SemVer.parse(text: String): SemVer?` and `SemVer.compareTo` in `core/Version.kt` (used by Tasks 6 and 8); check script steps `lint`, `test`, `build`, `all`.

- [ ] **Step 1: Scaffold**

Run: `cd ~/git/new-repo-templating && ./setup.sh savehalla ~/git/savehalla --addon shell --visibility public`
Expected: `~/git/savehalla` with a git repo and one initial state, `scripts/check-shell.sh` present.

- [ ] **Step 2: Write the failing test**

`coreTest/VersionTest.kt`: `parsesRommVersion` asserts `SemVer.parse("5.5.2") == SemVer(5, 5, 2)`; `ignoresSuffix` asserts `SemVer.parse("5.6.0-beta.1") == SemVer(5, 6, 0)`; `rejectsGarbage` asserts `SemVer.parse("dev") == null`; `orders` asserts `SemVer(5, 5, 0) < SemVer(5, 10, 0)`.

- [ ] **Step 3: Copy muninn's Android setup and add the core module**

Copy muninn's `android/` Gradle files, wrapper, `config/detekt.yml`, lint config, `scripts/check-android.sh`, `scripts/release-version.sh`, `android.yml`, `release.yml` and `codecov.yml`; rename `muninn` to `savehalla` (Gradle properties `savehalla.versionCode`, `savehalla.versionName`, release secrets `SAVEHALLA_KEYSTORE_BASE64`, `SAVEHALLA_KEYSTORE_PASSWORD`, `SAVEHALLA_KEY_ALIAS`, `SAVEHALLA_KEY_PASSWORD`). Drop muninn's Shizuku, bench and third_party pieces. `:core` uses `kotlin("jvm")`, the serialization plugin, ktlint, detekt and Kover; `:app` depends on `:core` and aggregates its coverage with `kover(project(":core"))`. `check-android.sh` runs `ktlintCheck detekt lintDebug` for `lint`, `:core:test testDebugUnitTest koverVerifyDebug koverXmlReportDebug` for `test`, `assembleDebug assembleRelease` for `build`. `release.yml` keeps the certificate check, but `android/release-certificate.sha256` holds the placeholder `pending: release keystore not created yet` and the release job fails with that message until the maintainer approves the keystore (Spec, Open). `MainActivity` shows an empty Compose `Surface`.

- [ ] **Step 4: Implement `SemVer` in `core/Version.kt`**

`data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer>` with `companion fun parse(text: String): SemVer?` reading the leading `N.N.N`.

- [ ] **Step 5: Run the checks**

Run: `scripts/check-android.sh all && scripts/check-base.sh && scripts/check-shell.sh`
Expected: all three exit 0; Kover reports at least 80%.

- [ ] **Step 6: Required checks and CodeQL**

Add `android-lint`, `android-test`, `android-build` to `requiredChecks` in `.github/repo-standards.json` with `"coverage": true`; add `java-kotlin` to CodeQL with a manual build step (`./gradlew assembleDebug` in `android/`), as muninn does. Move the spec, this plan, `PRODUCT.md` and `.impeccable/` into the repo. Write the first README: what the app does, that it needs root, the Phase 1 status, the badges row as muninn's (Codecov badge token added later), the licence line naming sigil's MPL-2.0.

- [ ] **Step 7: Commit, create the repository, apply settings**

```bash
git add -A
git commit -m "chore: scaffold SaveHalla with checks and an empty app"
gh repo create ThePrismSystem/savehalla --public --source . --push
~/git/new-repo-templating/apply-settings.sh ThePrismSystem/savehalla --dry-run
~/git/new-repo-templating/apply-settings.sh ThePrismSystem/savehalla
```

Expected: the dry run lists merge commits only, the main ruleset with signed commits, PRs and the required checks, and the release-tags ruleset; the real run applies them; the first CI run on `main` is green except the Codecov upload, which waits for the token.

- [ ] **Step 8: Tell the maintainer** the repository is up, so they can install the Codecov and Renovate apps, add `CODECOV_TOKEN`, and send the README badge token.

---

### Task 2: Emulator definitions

**Files:**

- Create: `core/definitions/EmulatorDefinition.kt`, `core/definitions/DefinitionLoader.kt`, `core/definitions/IniFile.kt`, `core/definitions/PathTemplate.kt`, `core/definitions/StateRule.kt`
- Create: `android/core/src/main/resources/emulators/{dolphin,eden,azahar,duckstation,armsx1,pcsx2,ppsspp}.json`
- Create: `android/core/src/test/resources/fixtures/<definition id>/...` (one tree per definition)
- Test: `coreTest/definitions/DefinitionLoaderTest.kt`, `coreTest/definitions/IniFileTest.kt`, `coreTest/definitions/DefinitionFixturesTest.kt`

**Interfaces:**

- Produces:
  - `data class EmulatorDefinition(val id: String, val name: String, val packages: List<String>, val layout: String, val platforms: List<String>, val extensions: Map<String, List<String>>, val saveRoot: List<String>, val options: List<OptionSource>, val states: List<StateRule>, val cardsNamedByTitle: Boolean = false)`; `extensions` maps a sigil platform slug to lower-case extensions; `saveRoot` lists candidate templates, first existing wins.
  - `data class OptionSource(val file: String, val section: String, val key: String, val option: String, val default: String? = null)`: reads `key` in `[section]` of the INI `file` (relative to the save root) and passes it to sigil as `option`.
  - `data class StateRule(val folder: String, val pattern: String, val id: IdForm)` where `pattern` is a regex over the file name with named groups `id` and `slot`; `enum class IdForm { TITLE_ID, SAVE_ID, ASCII_TITLE_ID }`; `fun StateRule.matches(fileName: String, game: GameIdentity): Int?` returns the slot.
  - `object DefinitionLoader { fun loadAll(extra: List<String> = emptyList()): List<EmulatorDefinition>; fun forPackage(pkg: String, extra: List<String> = emptyList()): EmulatorDefinition? }`, where `extra` holds more definition JSON texts
  - `object IniFile { fun parse(text: String): Map<String, Map<String, String>> }` (case-sensitive sections and keys, `;` and `#` comments, Qt-style keys with backslashes kept as written).
  - `object PathTemplate { fun resolve(template: String, pkg: String, shared: String = "/storage/emulated/0"): String }` with placeholders `{shared}`, `{android_data}` (`{shared}/Android/data/<pkg>`), `{app_data}` (`/data/data/<pkg>`).
- Consumes: `GameIdentity` from Task 10 (define it here first in `core/library/GameIdentity.kt` as `data class GameIdentity(val platform: String, val titleId: String, val saveId: String, val rawSerial: String, val features: Int)`; Task 10 only uses it).

Definition facts. Check each path against the emulator's own source (facts only) and record the source file in a `"sources"` array in the JSON; correct the definition where the source disagrees, as a ledgered ruling:

| id | packages | layout | platforms | save root | options | states |
|---|---|---|---|---|---|---|
| dolphin | `org.dolphinemu.dolphinemu`, `com.joeyos.dolphinemu` | `dolphin_standalone` | gamecube, wii | `{android_data}/files` | `Config/Dolphin.ini` `[Core] SlotA` → `SlotA`, `MemoryCardSize` → `MemoryCardSize` | `StateSaves`, `^(?<id>[A-Z0-9]{4})[A-Z0-9]{2}\.s(?<slot>\d{2})$`, `ASCII_TITLE_ID` |
| eden | `dev.eden.eden_emulator`, `dev.legacy.eden_emulator`, `dev.igawa6.edenduo` | `eden` | switch | `{android_data}/files` | none | none |
| azahar | `org.azahar_emu.azahar`, `io.github.rfandango.azahar`, `io.github.lime3ds.android` (layout `lime3ds` in its own file if the layouts differ) | `azahar` | 3ds | the user folder Azahar stores in its shared preferences (read via the helper), then `{shared}/Azahar` | none | `states`, `^(?<id>[0-9A-F]{16})\.(?<slot>\d{2})\.cst$`, `TITLE_ID` |
| duckstation | `com.github.stenzek.duckstation` | `duckstation` | psx | `{android_data}/files` | `settings.ini` `[MemoryCards] Card1Type` → `Card1Type` (default `PerGameTitle`), `Card2Type` → `Card2Type` | `savestates`, `^(?<id>[A-Z]{4}-\d{5})_(?<slot>\d+)\.sav$`, `TITLE_ID`; `cardsNamedByTitle: true` |
| armsx1 | `com.nanodata.armsx` | `armsx1` | psx | `{android_data}/files` | none | none until confirmed on the device |
| pcsx2 | `xyz.aethersx2.android`, `com.armsx2`, `com.armsx2.nightly` | `pcsx2_standalone` | ps2 | `{android_data}/files` | the emulator's settings INI `[MemoryCards] Slot1_Filename` → `Slot1_Filename`, `Slot2_Filename` → `Slot2_Filename` | `sstates`, `^(?<id>[A-Z]{4}-\d{5}) \([0-9A-F]{8}\)\.(?<slot>\d{2})\.p2s$`, `TITLE_ID` |
| ppsspp | `org.ppsspp.ppsspp`, `org.ppsspp.ppssppgold` | `ppsspp_standalone` | psp | the memory stick folder named in PPSSPP's `memstick_dir.txt` (read via the helper), then `{android_data}/files`, then `{shared}` | none | `PSP/PPSSPP_STATE`, `^(?<id>[A-Z]{4}\d{5})_\d\.\d{2}_(?<slot>\d+)\.ppst$`, `TITLE_ID` |

When the new Thor is paired, list its packages (`pm list packages`) and note in the ledger which definitions cover an installed emulator; a missing one is not removed.

A definition whose save root comes from another app's file has a `"saveRootFrom"` entry `{ "file": "<template>", "format": "prefs-xml" | "text", "key": "<name>" }`; add that field to `EmulatorDefinition` as `val saveRootFrom: SaveRootSource? = null` with `data class SaveRootSource(val file: String, val format: String, val key: String? = null)`.

- [ ] **Step 1: Write the failing tests**

`IniFileTest`: `readsSectionsAndKeys` (`"[Core]\nSlotA = 8\n"` gives `mapOf("Core" to mapOf("SlotA" to "8"))`), `skipsComments`, `keepsQtKeys` (`Paths\\gamedirs\\1\\path=x` kept as the key `Paths\gamedirs\1\path`), `lastValueWins`.
`DefinitionLoaderTest`: `loadsSevenDefinitions` (ids exactly `armsx1, azahar, dolphin, duckstation, eden, pcsx2, ppsspp`), `everyLayoutIsKnownToSigil` (each `layout` is in a list copied from sigil's `docs/platforms/README.md` layout table into `coreTest/definitions/SigilLayouts.kt`), `packagesAreUnique`, `forPackageFindsDolphin` (`forPackage("org.dolphinemu.dolphinemu")!!.id == "dolphin"`), `stateRegexesCompile`.
`DefinitionFixturesTest`, one test per definition with states: `dolphinStateSlot` (`StateRule.matches("GZLE01.s03", GameIdentity("gamecube", "475A4C45", "GZLE", "GZLE", 0)) == 3`), `dolphinStateOtherGame` (`"GALE01.s01"` gives null for that game), `azaharStateSlot`, `duckstationStateSlot` (`"SLUS-00594_2.sav"` with title ID `SLUS-00594` gives 2), `pcsx2StateSlot`, `ppssppStateSlot` (`"ULUS10041_1.00_4.ppst"` gives 4); `dolphinOptionsFromFixture` reads `fixtures/dolphin/Config/Dolphin.ini` (with `SlotA = 1`) and returns `mapOf("SlotA" to "1")`; `duckstationDefaultsCardType` returns `Card1Type=PerGameTitle` when `settings.ini` has no `[MemoryCards]`.

- [ ] **Step 2: Run the tests to see them fail**

Run: `./gradlew :core:test --tests '*definitions*'`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement the five files and the seven JSON definitions**

`DefinitionLoader` reads `emulators/*.json` from the classpath with kotlinx.serialization (`ignoreUnknownKeys = false`, so a typo fails the test). `fun EmulatorDefinition.readOptions(read: (String) -> String?): Map<String, String>` applies `OptionSource`s, using `default` when the file or key is missing. `ASCII_TITLE_ID` decodes the hex title ID to ASCII (`475A4C45` → `GZLE`).

- [ ] **Step 4: Run the tests to see them pass**

Run: `./gradlew :core:test --tests '*definitions*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/core
git commit -m "feat(core): add emulator definitions for the first seven emulators"
```

---

### Task 3: Helper protocol and path rules

**Files:**

- Create: `core/helper/Frame.kt`, `core/helper/HelperMessages.kt`, `core/helper/PathPolicy.kt`, `core/helper/PackagesList.kt`, `core/helper/HelperRequestHandler.kt`, `core/helper/HelperSession.kt`
- Test: `coreTest/helper/FrameTest.kt`, `coreTest/helper/PathPolicyTest.kt`, `coreTest/helper/PackagesListTest.kt`, `coreTest/helper/HelperRequestHandlerTest.kt`, `coreTest/helper/HelperSessionTest.kt`

**Interfaces:**

- Produces:
  - `object FrameCodec { const val MAX_HEADER = 65_536; const val MAX_PAYLOAD = 1_048_576; fun write(out: OutputStream, header: ByteArray, payload: ByteArray = ByteArray(0)); fun read(input: InputStream): Frame? }`, `class Frame(val header: ByteArray, val payload: ByteArray)`. Layout: big-endian u32 header length, header (UTF-8 JSON), big-endian u32 payload length, payload. `read` returns null at a clean end of stream and throws `FrameTooLarge` past either limit.
  - `@Serializable sealed interface HelperRequest { val id: Long }` with `Hello(id, protocol: Int, appVersionCode: Long, packages: List<String>)`, `Walk(id, root: String, maxDepth: Int)`, `ListDir(id, path: String)`, `Stat(id, path: String)`, `Read(id, path: String, offset: Long, length: Int)`, `ReadText(id, path: String)` (whole file up to 1 MiB, for settings files), `Watch(id, packages: List<String>)`, `Stop(id)`; JSON class discriminator `op`.
  - `@Serializable sealed interface HelperResponse { val id: Long }` with `HelloOk(id, protocol, helperVersionCode: Long, starter: String, startedAtMs: Long)`, `Entries(id, entries: List<FileEntry>)`, `StatResult(id, entry: FileEntry?)`, `Data(id, eof: Boolean)` (bytes in the frame payload), `Text(id, text: String?)`, `Ok(id)`, `Failure(id, code: FailureCode, message: String)`; `enum class FailureCode { REJECTED_PATH, NOT_FOUND, IO, BAD_REQUEST, WRONG_PROTOCOL }`.
  - `@Serializable data class FileEntry(val path: String, val isDirectory: Boolean, val size: Long, val mtimeMs: Long)`; in `Entries` from `Walk`, `path` is relative to the root.
  - `@Serializable data class HelperEvent(val type: EventType, val pkg: String, val pid: Int, val atMs: Long)` pushed in frames with `id = 0`; `enum class EventType { STARTED, DIED, RESUMED, PAUSED }`.
  - `object HelperJson { val json: Json }` shared by both ends.
  - `class PathPolicy(packages: Set<String>, volumes: List<Volume>)` with `fun check(path: String): File` (canonical file, its backing path when `path` is under a FUSE volume) that throws `PathRejected`; `data class Volume(val fuse: String, val backing: String)`, defaults `Volume("/storage/emulated/0", "/data/media/0")` plus one per SD card `Volume("/storage/<uuid>", "/mnt/media_rw/<uuid>")`. Allowed roots per package: `/data/data/<pkg>`, `/data/user/0/<pkg>`, `<volume backing>/Android/data/<pkg>`.
  - `object PackagesList { fun uidOf(text: String, pkg: String): Int? }` reading `/data/system/packages.list` lines `<pkg> <uid> ...`.
  - `class HelperRequestHandler(policy: () -> PathPolicy, onHello: (Hello) -> HelloOk, onWatch: (List<String>) -> Unit, onStop: () -> Unit)` with `fun handle(request: HelperRequest): Pair<HelperResponse, ByteArray>`; `Walk` caps at 20 000 entries and `maxDepth` 12 (sigil's depth); `Read` caps `length` at `MAX_PAYLOAD`.
  - `class HelperSession(input: InputStream, output: OutputStream, scope: CoroutineScope)` with `suspend fun call(request: HelperRequest): Pair<HelperResponse, ByteArray>`, `val events: SharedFlow<HelperEvent>`, `fun close()`; ids come from an `AtomicLong`, replies are matched by id, a reader coroutine dispatches frames, and a closed stream fails pending calls with `HelperGone`.

- [ ] **Step 1: Write the failing tests**

`FrameTest`: `roundTripsHeaderAndPayload`, `returnsNullAtEndOfStream`, `rejectsOversizedHeader` (`MAX_HEADER + 1` throws `FrameTooLarge`), `rejectsOversizedPayload`.
`PathPolicyTest` (temp dirs standing in for `/data/data` and `/data/media/0`, injected through a `PathPolicy` constructor parameter `rootPrefix`): `allowsAndroidDataOfWatchedPackage`, `mapsFuseToBacking` (`/storage/emulated/0/Android/data/pkg/files/x` checks to `<backing>/Android/data/pkg/files/x`), `rejectsOtherPackage`, `rejectsDotDot` (`/data/data/pkg/../other/x`), `rejectsSymlinkOutOfRoot` (a link inside the root pointing to `/etc`), `acceptsSpacesAndUnicode` (`GC/USA/Card A/01-GZLE-Pokémon.gci`), `rejectsPrefixTrick` (`/data/data/pkg2` when only `pkg` is watched).
`PackagesListTest`: `findsUid` (`"io.github.theprismsystem.savehalla 10234 0 /data/user/0/... default:targetSdkVersion=36 3003 0 1 1"` gives 10234), `missingIsNull`.
`HelperRequestHandlerTest`: `walkListsRelativePaths`, `walkStopsAtDepth`, `readReturnsSlice` (offset 3, length 4 of `"0123456789"` gives `"3456"` and `eof = false`), `readAtEndIsEof`, `readClampsLength`, `rejectedPathIsFailure` (`Failure(code = REJECTED_PATH)`), `missingFileIsNotFound`, `stopCallsOnStop`.
`HelperSessionTest` (piped streams with a fake helper loop): `matchesRepliesById` (two concurrent calls answered in reverse order), `deliversEvents`, `pendingCallFailsWhenStreamCloses`.

- [ ] **Step 2: Run the tests to see them fail**

Run: `./gradlew :core:test --tests '*helper*'`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement the six files**

`PathPolicy.check` canonicalizes with `File.canonicalFile` after mapping FUSE to backing, then requires the result to equal an allowed root or start with it plus `/`.

- [ ] **Step 4: Run the tests to see them pass**

Run: `./gradlew :core:test --tests '*helper*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/core
git commit -m "feat(core): add the helper protocol and path rules"
```

---

### Task 4: Event log parsing and close detection

**Files:**

- Create: `core/watch/EventLogParser.kt`, `core/watch/ProcSnapshot.kt`, `core/watch/CloseDetector.kt`
- Create: `android/core/src/test/resources/eventlog/api30.txt`, `android/core/src/test/resources/eventlog/api35.txt`
- Test: `coreTest/watch/EventLogParserTest.kt`, `coreTest/watch/ProcSnapshotTest.kt`, `coreTest/watch/CloseDetectorTest.kt`

**Interfaces:**

- Consumes: `HelperEvent`, `EventType` (Task 3).
- Produces:
  - `object EventLogParser { fun parse(line: String, watched: Set<String>, nowMs: Long): HelperEvent? }` for `am_proc_start` (`[user,pid,uid,process,type,component]`), `am_proc_died` (`[user,pid,process,...]`), `wm_on_resume_called` and `am_on_resume_called` (`[token,component,reason]`), `wm_on_paused_called` and `am_on_paused_called`. The package is the process name before any `:`, or the component's package.
  - `object ProcSnapshot { fun read(procRoot: File, watched: Set<String>): Map<Int, String>; fun diff(before: Map<Int, String>, after: Map<Int, String>, nowMs: Long): List<HelperEvent> }` reading `/proc/<pid>/cmdline`.
  - `class CloseDetector(private val backgroundMs: Long = 30_000)` with `fun onEvent(event: HelperEvent): List<String>` and `fun onTick(nowMs: Long): List<String>`, both returning packages that just closed.

Close rules: `DIED` of a package's last known pid closes it at once. `PAUSED` starts a background timer; `RESUMED` or `STARTED` cancels it; a timer reaching `backgroundMs` closes the package once. A package reported closed stays closed until its next `STARTED` or `RESUMED`.

- [ ] **Step 1: Capture the fixtures**

On an API 30 and an API 35 x86_64 emulator image, run `adb shell logcat -b events -d -v brief` after opening and closing Settings, and keep the `am_proc_*` and `*_on_resume_called`/`*_on_paused_called` lines (with Settings' package) in the two fixture files.

- [ ] **Step 2: Write the failing tests**

`EventLogParserTest`: for each fixture file, `parsesStartOfWatchedPackage`, `parsesDeath`, `parsesResumeAndPause`, `ignoresUnwatched`, `ignoresSubprocessNameSuffix` (`org.dolphinemu.dolphinemu:sandbox` counts as the package), `ignoresGarbage`.
`ProcSnapshotTest` (fake `/proc` tree): `readsWatchedCmdlines`, `diffReportsStartAndDeath`.
`CloseDetectorTest`: `deathClosesAtOnce`, `backgroundClosesAfterThirtySeconds` (pause at 0, tick at 29 999 gives nothing, tick at 30 000 gives the package), `resumeCancelsTimer`, `closesOnlyOnce`, `deathOfOldPidAfterRestartDoesNotClose` (start pid 1, start pid 2, death pid 1 gives nothing).

- [ ] **Step 3: Run the tests to see them fail**

Run: `./gradlew :core:test --tests '*watch*'`
Expected: FAIL, unresolved references.

- [ ] **Step 4: Implement the three files**

- [ ] **Step 5: Run the tests to see them pass**

Run: `./gradlew :core:test --tests '*watch*'`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add android/core
git commit -m "feat(core): parse emulator start and close from the event log"
```

---

### Task 5: The helper process and its client

**Files:**

- Create: `app/helper/HelperMain.kt`, `app/helper/HelperServer.kt`, `app/helper/EventFollower.kt`, `app/helper/AppWaker.kt`, `app/helper/HelperProbe.kt`
- Create: `app/helper/HelperClient.kt`, `app/files/RootFileAccess.kt`, `app/files/FileAccessFor.kt`
- Create: `scripts/device-test.sh`
- Modify: `.github/workflows/android.yml`, `.github/repo-standards.json`, `scripts/check-android.sh`, `android/app/build.gradle.kts`
- Test: `appTest/files/RootFileAccessTest.kt`, `appTest/files/FileAccessForTest.kt`, `appDevice/helper/HelperDeviceTest.kt`

**Interfaces:**

- Consumes: everything in Task 3; `EventLogParser`, `ProcSnapshot` (Task 4); `SigilFileAccess`, `SigilFileEntry`, `SigilReadable` from the sigil AAR (added to `android/app/libs` in this task, with `scripts/verify-sigil.sh` checking its SHA-256; Task 9 uses it).
- Produces:
  - `object HelperMain { @JvmStatic fun main(args: Array<String>) }`, run as `CLASSPATH=<apk> app_process /system/bin --nice-name=savehalla-helper io.github.theprismsystem.savehalla.helper.HelperMain --starter <su|thor|external> --version <versionCode>`. It finds the app's UID with `PackagesList.uidOf`, binds `LocalServerSocket("io.github.theprismsystem.savehalla.helper")`, accepts only peers whose `credentials.uid` is that UID, serves `HelperRequestHandler`, and exits on `Stop` or when the bind fails (another helper owns the name).
  - `EventFollower` runs `logcat -b events -T 1 -v brief` (as root) and feeds `EventLogParser`; if logcat exits or prints nothing parsable for 60 s while watched packages run, it switches to `ProcSnapshot` every 2 s.
  - `AppWaker.wake(pkg: String)` runs `am broadcast --user 0 -n io.github.theprismsystem.savehalla/.work.WakeReceiver -a io.github.theprismsystem.savehalla.EMULATOR_CLOSED --es package <pkg>` when no client is connected.
  - `class HelperClient(context: Context)` with `suspend fun connect(): HelperSession?` (null when nothing listens), which rejects a server whose peer UID isn't 0.
  - `class RootFileAccess(session: HelperSession) : SigilFileAccess` with `list`, `read`, `open` (positional reads through `Read` in 1 MiB pieces); `write`, `remove`, `rename`, `makeFolder` and `writeAt` return false in Phase 1.
  - `object FileAccessFor { fun pick(root: String, session: HelperSession): SigilFileAccess }` gives `RootFileAccess` for paths under `/data/` or any `Android/data/`, and sigil's `PosixFileAccess` elsewhere.
  - `HelperProbe.main` connects as whoever runs it and exits 0 when served, 3 when refused, for the device test.

- [ ] **Step 1: Write the failing tests**

`RootFileAccessTest` (a `HelperSession` over piped streams to a `HelperRequestHandler` on a temp dir): `listsFolder`, `readsWholeFile`, `opensAndReadsAcrossChunks` (a 3 MiB file read through `open` matches byte for byte, with at least 3 `Read` requests), `writeIsRefused`.
`FileAccessForTest`: `androidDataUsesRoot`, `dataDataUsesRoot`, `sharedStorageUsesPosix`.
`HelperDeviceTest` (instrumented; `scripts/device-test.sh` has started the helper with `adb shell su 0` and set SELinux permissive on the test emulator): `helloAnswers`, `walksAppOwnAndroidData` (files written by the test under the app's own `Android/data`), `refusesPathOfUnwatchedPackage`, `reportsStartAndDeathOfWatchedPackage` (watches `com.android.settings`, opens and force-stops it), and the script's probe run as shell user 2000 exits 3.

- [ ] **Step 2: Run the unit tests to see them fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*files*'`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement the helper, client and file access**

Mark `HelperMain`, `HelperServer`, `EventFollower`, `AppWaker`, `HelperProbe` and `HelperClient` `@DeviceOnly`. Keep the APK's native libraries extracted (`packaging.jniLibs.useLegacyPackaging = true`) so sigil loads in the app process.

- [ ] **Step 4: Run the unit tests to see them pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*files*'`
Expected: PASS.

- [ ] **Step 5: Add the device test job**

`scripts/device-test.sh` installs the debug and test APKs, runs `adb root`, `adb shell setenforce 0`, starts the helper with the `external` starter, runs `connectedDebugAndroidTest`, runs the probe as shell, and stops the helper. `check-android.sh device` calls it. `android.yml` gains job `android-device` on `reactivecircus/android-emulator-runner` (pinned by SHA, API 34, `google_apis`, x86_64) that runs `scripts/check-android.sh device`; add `android-device` to the required checks and rerun `apply-settings.sh`.

Run: `scripts/check-android.sh device` (against a local API 34 google_apis emulator)
Expected: all instrumented tests pass and the probe line reads `probe refused (3)`.

- [ ] **Step 6: Commit**

```bash
git add android scripts .github
git commit -m "feat(helper): run a root helper that serves files and emulator events"
```

---

### Task 6: Root starters and start at boot

**Files:**

- Create: `core/start/StartCommand.kt`, `app/start/Starter.kt`, `app/start/SuStarter.kt`, `app/start/ThorServiceStarter.kt`, `app/start/HelperLauncher.kt`, `app/start/BootReceiver.kt`
- Test: `coreTest/start/StartCommandTest.kt`, `appTest/start/HelperLauncherTest.kt`

**Interfaces:**

- Consumes: `HelperClient`, `HelperSession`, `Hello`/`HelloOk` (Tasks 3, 5); `SemVer` not needed.
- Produces:
  - `object StartCommand { const val MAX_LENGTH = 255; fun build(apkPath: String, starter: String, versionCode: Long): String }` producing `CLASSPATH=<apk> setsid app_process /system/bin --nice-name=savehalla-helper io.github.theprismsystem.savehalla.helper.HelperMain --starter <s> --version <v> >/dev/null 2>&1 &`, throwing when the result is longer than `MAX_LENGTH`.
  - `interface Starter { val id: String; suspend fun available(): Boolean; suspend fun start(command: String): StartResult }` with `sealed interface StartResult { data object Sent; data object Denied; data class Failed(val reason: String) }`.
  - `SuStarter` (libsu `Shell.getShell()`, `Shell.isAppGrantedRoot()`), `ThorServiceStarter` (reflective `android.os.ServiceManager.getService("PServerBinder")`; transaction 0; data `writeStringArray(arrayOf(command, "0"))`, no interface token; available when the service is non-null).
  - `class HelperLauncher(starters: List<Starter>, connect: suspend () -> HelperSession?, appVersionCode: Long, packages: () -> List<String>, clock: () -> Long, sleep: suspend (Long) -> Unit)` with `suspend fun ensureRunning(preferred: String?): LaunchResult`; `sealed interface LaunchResult { data class Running(val session: HelperSession, val hello: HelloOk); data object NoRoot; data object Denied; data class NoReply(val starter: String) }`. It connects first; a helper with another `helperVersionCode` gets `Stop` and is replaced; otherwise it starts with the preferred starter (else Thor service, then su), and polls `connect` every 250 ms for 10 s.
  - `BootReceiver` (`BOOT_COMPLETED` only; the helper needs the user unlocked) enqueues a one-time expedited `StartHelperWorker` when "Start at boot" is on (setting from Task 8's `SettingsStore`; until then a constant `true`).

- [ ] **Step 1: Write the failing tests**

`StartCommandTest`: `buildsCommand` (exact string for apk `/data/app/~~abc==/io.github.theprismsystem.savehalla-xyz==/base.apk`, starter `thor`, version 7), `staysUnderLimitForLongestRealisticApkPath` (an APK path of 120 characters gives at most 255), `rejectsTooLong`.
`HelperLauncherTest` (fake starters and connections): `usesRunningHelper`, `restartsAHelperFromAnotherVersion` (connect gives a helper with version 6 while the app is 7: `Stop` sent, starter called, new helper with 7 returned), `prefersThorServiceWhenAvailable`, `fallsBackToSu`, `noRootWhenNoStarterAvailable`, `deniedIsReported`, `noReplyAfterTenSeconds` (fake clock, 40 polls).

- [ ] **Step 2: Run the tests to see them fail**

Run: `./gradlew :core:test --tests '*start*' :app:testDebugUnitTest --tests '*start*'`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement the starters, launcher and receiver**

`SuStarter`, `ThorServiceStarter` and `BootReceiver` are `@DeviceOnly`.

- [ ] **Step 4: Run the tests to see them pass**

Run: `./gradlew :core:test --tests '*start*' :app:testDebugUnitTest --tests '*start*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(start): start the helper through su or the Thor root service"
```

---

### Task 7: RomM client

**Files:**

- Create: `core/romm/RommClient.kt`, `core/romm/RommModels.kt`, `core/romm/RommException.kt`, `core/romm/Redact.kt`
- Create: `test/romm/compose.yml`, `scripts/romm-test-server.sh`, `test/romm/library/roms/gba/SaveHalla Test (USA).gba` (a 192-byte synthetic GBA header, game code `SHTE`), `test/romm/library/roms/ngc/SaveHalla Disc (USA).iso` (a synthetic 32 KiB GameCube header, game ID `GSHE01`)
- Modify: `android/core/build.gradle.kts` (JVM test suite `integrationTest`), `scripts/check-android.sh` (`integration` step), `.github/workflows/android.yml` (job `romm-integration`), `.github/repo-standards.json`
- Test: `coreTest/romm/RommClientTest.kt`, `coreTest/romm/RedactTest.kt`, `coreIt/romm/RommIntegrationTest.kt`

**Interfaces:**

- Produces:
  - `class RommClient(baseUrl: HttpUrl, token: () -> String?, http: OkHttpClient)` with suspend functions: `heartbeat(): Heartbeat` (`version` from `SYSTEM.VERSION`); `startDeviceSignIn(identifier: String, name: String, clientVersion: String, scopes: List<String>): DeviceCode`; `pollDeviceToken(deviceCode: String): TokenPoll`; `platforms(): List<RommPlatform>`; `roms(platformId: Int, offset: Int, limit: Int): RomPage` (`with_files=true`); `uploadSave(upload: SaveUpload): RommSave`; `uploadState(upload: StateUpload): RommState`; `saves(romId: Int, slot: String): List<RommSave>`.
  - `data class DeviceCode(val deviceCode: String, val userCode: String, val verificationPath: String, val verificationPathComplete: String, val expiresIn: Int, val interval: Int)`.
  - `sealed interface TokenPoll { data object Pending; data object SlowDown; data object Denied; data object Expired; data class Granted(val token: String, val deviceId: String, val expiresAt: String?) }` mapped from 200 and from 400 `detail` `authorization_pending`, `slow_down`, `access_denied`, `expired_token`.
  - `data class SaveUpload(val romId: Int, val emulator: String, val emulatorVersion: String, val slot: String, val deviceId: String, val contentHash: String, val keep: Int?, val fileName: String, val body: File)`: `keep = null` sends `autocleanup=false`, otherwise `autocleanup=true&autocleanup_limit=<keep>`; multipart field `saveFile`.
  - `data class StateUpload(val romId: Int, val emulator: String, val emulatorVersion: String, val deviceId: String, val fileName: String, val body: File)`; multipart field `stateFile`.
  - `RommPlatform(id, slug, name)`, `RomPage(items: List<CatalogRom>, total: Int)`, `CatalogRom(id: Int, name: String?, fsName: String, platformSlug: String, titleId: String?, regions: List<String>, revision: String?, hashes: Set<String>)` where `hashes` holds the ROM's and each file's `crc_hash`, `md5_hash`, `sha1_hash` in lower case; `RommSave(id, fileName, slot, updatedAt, contentHash)`, `RommState(id, fileName, updatedAt)`.
  - `sealed class RommException : Exception { Unauthorized; Conflict(detail); Http(code: Int, detail: String?); Unreachable(cause) }`: 401 and 403 give `Unauthorized`, 409 `Conflict`, other non-2xx `Http`, `IOException` `Unreachable`. Messages never include the URL or token.
  - `object Redact { fun line(text: String, server: String?, token: String?): String }` replacing the server address (with and without scheme) and the token with `<server>` and `<token>`.

- [ ] **Step 1: Write the failing unit tests**

`RommClientTest` (MockWebServer): `heartbeatReadsVersion`, `deviceSignInSendsScopes` (body has `requested_scopes` exactly `me.read, roms.read, platforms.read, assets.read, assets.write, devices.read, devices.write`), `pollMapsEveryOutcome` (five responses, five results), `romsCollectsAllHashesLowerCase`, `uploadSaveSendsQueryAndMultipart` (query has `rom_id`, `emulator=dolphin_standalone`, `emulator_version`, `slot`, `device_id`, `content_hash`, `autocleanup=true`, `autocleanup_limit=10`; part `saveFile` with the file name), `uploadSaveWithoutKeepTurnsCleanupOff`, `uploadStateSendsMultipart`, `bearerTokenSent`, `unauthorizedOn401`, `conflictOn409`, `httpOnOtherErrors`, `unreachableWhenServerDown`, `exceptionTextHasNoTokenOrUrl`.
`RedactTest`: `replacesServerWithAndWithoutScheme`, `replacesToken`, `leavesOtherTextAlone`, `nullsAreNoOps`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*romm*'`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement the client, models, exceptions and `Redact`**

- [ ] **Step 4: Run them to see them pass**

Run: `./gradlew :core:test --tests '*romm*'`
Expected: PASS.

- [ ] **Step 5: Write the integration tests**

`scripts/romm-test-server.sh up` starts `rommapp/romm:5.5.2` and `mariadb` from `test/romm/compose.yml` on `127.0.0.1:18090` with a fresh temp copy of `test/romm/library`, waits for `/api/heartbeat`, creates admin `itest` through `POST /api/users` (CSRF cookie and `x-csrftoken` header, JSON body), runs `POST /api/tasks/scan` and waits until both test ROMs are listed; it prints `ROMM_TEST_URL`, `ROMM_TEST_USER`, `ROMM_TEST_PASSWORD` for the tests. `down` removes the containers and the temp library.
`RommIntegrationTest`: `heartbeatIs552`, `deviceSignInGrantsTokenAfterApproval` (start, approve with `POST /api/auth/device/approve` as `itest`, poll gives `Granted` with a device ID), `deniedSignInIsDenied`, `platformsAndRomsListTheTestGames` (the GameCube ROM's `titleId` is set), `uploadSaveKeepsOnlyTheLimit` (three uploads with `keep = 2` leave two saves in the slot), `secondDeviceSlotIsSeparate`, `uploadStateTwiceKeepsOneState` (same file name, new content: one state with the new size), `badTokenIsUnauthorized`.

Run: `scripts/check-android.sh integration`
Expected: the server starts, all integration tests pass, the server is removed.

- [ ] **Step 6: Add the CI job** `romm-integration` (runs `scripts/check-android.sh integration`, uploads Kover XML with Codecov flag `integration`), add it to the required checks and rerun `apply-settings.sh`.

- [ ] **Step 7: Commit**

```bash
git add android/core scripts test .github
git commit -m "feat(romm): add the RomM client with tests against RomM 5.5.2"
```

---

### Task 8: Sign-in, account and settings storage

**Files:**

- Create: `core/store/JsonFileStore.kt`, `core/signin/ServerCheck.kt`, `core/signin/DeviceSignIn.kt`, `core/settings/Settings.kt`
- Create: `app/account/TokenVault.kt`, `app/account/AccountRepository.kt`
- Test: `coreTest/store/JsonFileStoreTest.kt`, `coreTest/signin/ServerCheckTest.kt`, `coreTest/signin/DeviceSignInTest.kt`, `appDevice/account/TokenVaultDeviceTest.kt`

**Interfaces:**

- Consumes: `RommClient`, `DeviceCode`, `TokenPoll`, `RommException` (Task 7); `SemVer` (Task 1).
- Produces:
  - `class JsonFileStore<T>(file: File, serializer: KSerializer<T>, default: () -> T)` with `fun read(): T`, `fun write(value: T)` (temp file, `FileDescriptor.sync`, rename) and `fun update(block: (T) -> T): T` under a lock.
  - `object ServerCheck { val MINIMUM = SemVer(5, 5, 0); fun check(heartbeat: Result<Heartbeat>): ServerCheckResult }` with `sealed interface ServerCheckResult { data object Ok; data object Unreachable; data object NotRomm; data class TooOld(val version: String) }` (a 2xx body without `SYSTEM.VERSION` is `NotRomm`).
  - `class DeviceSignIn(client: RommClient, sleep: suspend (Long) -> Unit, now: () -> Long)` with `suspend fun run(identifier: String, deviceName: String, appVersion: String, onCode: (DeviceCode) -> Unit): SignInResult`; `sealed interface SignInResult { data class SignedIn(val token: String, val deviceId: String); data object Denied; data object Expired }`. It polls every `interval` seconds, adds 5 s on each `SlowDown`, and stops at `expiresIn`.
  - `@Serializable data class Settings(val serverUrl: String? = null, val deviceName: String? = null, val deviceId: String? = null, val signedOut: Boolean = false, val backupStarted: Boolean = false, val notification: NotificationMode = NotificationMode.ALWAYS, val keepVersions: Int? = 10, val startAtBoot: Boolean = true, val starter: String? = null, val gameFolders: List<String> = emptyList(), val watched: Set<String> = emptySet(), val profiles: Map<String, String> = emptyMap())`; `enum class NotificationMode { ALWAYS, WHEN_NEEDED }`; `keepVersions` choices `null` (off: RomM keeps 1), 3, 5, 10, 20, 50.
  - `TokenVault(context)` (`@DeviceOnly`): AES-256-GCM key `savehalla.token` in the Android Keystore; `fun save(token: String)`, `fun load(): String?`, `fun clear()`; ciphertext and IV in `files/token.bin`.
  - `AccountRepository(settings: JsonFileStore<Settings>, vault: TokenVault)`: `token()`, `signIn(result: SignedIn, server: String, deviceName: String)`, `markSignedOut()`, `signOut()` (clears token, device ID and `backupStarted`).

- [ ] **Step 1: Write the failing tests**

`JsonFileStoreTest`: `defaultWhenMissing`, `roundTrips`, `updateIsAtomic` (100 parallel `update` increments give 100), `corruptFileFallsBackToDefaultAndKeepsCopy` (bad JSON is renamed `*.corrupt` and the default returned).
`ServerCheckTest`: `ok552`, `tooOld540`, `notRommWithoutVersion`, `unreachableOnException`.
`DeviceSignInTest` (fake client, fake clock): `grantedAfterTwoPendingPolls`, `slowDownAddsFiveSeconds`, `deniedStops`, `expiresAtDeadline`, `reportsCodeOnce`.
`TokenVaultDeviceTest`: `roundTrips`, `clearRemoves`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*store*' --tests '*signin*'`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass**

Run: `./gradlew :core:test --tests '*store*' --tests '*signin*'` and `scripts/check-android.sh device`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(account): sign in with RomM device codes and store the token encrypted"
```

---

### Task 9: sigil adapter

**Files:**

- Create: `core/library/GameIdentifier.kt`, `core/backup/SaveCollector.kt`
- Create: `app/sigil/SigilGameIdentifier.kt`, `app/sigil/SigilSaveCollector.kt`, `android/app/src/main/assets/licenses/` (sigil `LICENSE`, `THIRD_PARTY_LICENSES`)
- Create: `android/app/src/androidTest/assets/sigil/` (tiny synthetic fixtures: a GameCube `Card A` folder with one 8 KiB GCI named `01-GSHE-SaveHalla.gci`, a 32 KiB GameCube disc header with ID `GSHE01`)
- Test: `appDevice/sigil/SigilAdapterDeviceTest.kt`

**Interfaces:**

- Produces (in core, so later tasks test against fakes):
  - `interface GameIdentifier { fun identify(path: String, platform: String?): GameIdentity? }`
  - `interface SaveCollector { fun locate(game: GameIdentity, layout: String, contentPath: String, saveRoot: String, listing: List<String>, options: Map<String, String>, profile: String?): List<String>; fun collect(request: CollectRequest, into: File): CollectResult; fun cardIds(layout: String, saveRoot: String, cardPath: String): List<String>; fun profiles(layout: String, saveRoot: String): List<String> }`
  - `data class CollectRequest(val game: GameIdentity, val layout: String, val contentPath: String, val saveRoot: String, val listing: List<String>, val options: Map<String, String>, val profile: String?, val state: ByteArray?)`
  - `sealed interface CollectResult { data class Collected(val artifact: String, val contentHash: String, val identityHash: String, val changed: Boolean, val state: ByteArray, val size: Long) : CollectResult; data object NoSaves : CollectResult; data class Refused(val code: String, val problem: String?, val profiles: List<String>) : CollectResult }`; `code` is sigil's `SigilException` code name (`AMBIGUOUS`, `UNCOLLECTED`, `DAMAGED`, `IO`, `INVALID_ARG`).
- Consumes: `RootFileAccess`, `FileAccessFor` (Task 5); `GameIdentity` (Task 2).
- `SigilGameIdentifier` and `SigilSaveCollector` (`@DeviceOnly`) map to `Sigil.extract`, `SigilResult.persisted`, `Sigil.locateSaves`, `Sigil.collectTo`, `Sigil.listCard` and `Sigil.listProfiles`, choosing file access with `FileAccessFor`.

- [ ] **Step 1: Write the failing device tests**

`SigilAdapterDeviceTest` (fixtures copied to the app's own files dir, read with `PosixFileAccess`): `identifiesSyntheticGameCubeHeader` (`GameIdentity("gamecube", "47534845", "GSHE", ...)`), `locatesTheGci`, `collectsAUnitWithHashes` (non-empty `artifact`, `contentHash`, `changed = true` with no state), `secondCollectWithStateIsUnchanged`, `collectAfterEditIsChanged`, `noSavesForOtherGame`.

- [ ] **Step 2: Run them to see them fail**

Run: `scripts/check-android.sh device`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement the interfaces and the adapter**

- [ ] **Step 4: Run them to see them pass**

Run: `scripts/check-android.sh device`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(sigil): identify games and collect saves with sigil"
```

---

### Task 10: Library scan and hashes

**Files:**

- Create: `core/library/LocalGame.kt`, `core/library/FileHasher.kt`, `core/library/LibraryScanner.kt`
- Test: `coreTest/library/FileHasherTest.kt`, `coreTest/library/LibraryScannerTest.kt`

**Interfaces:**

- Consumes: `EmulatorDefinition` (Task 2), `GameIdentifier`, `GameIdentity` (Tasks 2, 9), `JsonFileStore` (Task 8).
- Produces:
  - `@Serializable data class FileHashes(val crc32: String, val md5: String, val sha1: String)` (lower-case hex); `object FileHasher { fun hash(file: File): FileHashes }` reading the file once.
  - `@Serializable data class LocalGame(val path: String, val size: Long, val mtimeMs: Long, val platform: String?, val identity: GameIdentity?, val hashes: FileHashes?)`; `@Serializable data class LibraryIndex(val games: List<LocalGame>)`.
  - `class LibraryScanner(definitions: List<EmulatorDefinition>, identifier: GameIdentifier, hashLimit: Long = 256L * 1024 * 1024)` with `fun scan(folders: List<File>, previous: LibraryIndex): LibraryIndex` and `fun ensureHashes(game: LocalGame): LocalGame`.

Rules: walk each folder recursively, skipping hidden entries; keep files whose lower-case extension appears in any definition; for an extension several platforms share (`.iso`), try `identify` with each candidate platform in the order the definitions list them, and the first result wins; reuse a previous entry when path, size and mtime match; hash files up to `hashLimit` during the scan; `.m3u`, `.cue` and their track files: keep the `.m3u` (else the `.cue`) as the game and skip the files it names.

- [ ] **Step 1: Write the failing tests**

`FileHasherTest`: `hashesKnownBytes` (`"abc"` gives CRC32 `352441c2`, MD5 `900150983cd24fb0d6963f7d28e17f72`, SHA-1 `a9993e364706816aba3e25717850c26c9cd0d89d`).
`LibraryScannerTest` (temp folders, fake identifier): `findsGamesByExtension`, `skipsHiddenAndUnknown`, `triesPlatformsForSharedExtension` (`.iso` identified as ps2 after gamecube returns null), `reusesUnchangedEntries` (identifier not called again), `rescansChangedFile`, `skipsHashOverLimit` (`hashes == null` for a sparse file of `hashLimit + 1` bytes), `ensureHashesHashesOnDemand`, `cueTracksAreNotGames`, `m3uWins`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*library*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass**

Run: `./gradlew :core:test --tests '*library*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/core
git commit -m "feat(library): scan game folders and keep each file's ID and hashes"
```

---

### Task 11: RomM catalog and matching

**Files:**

- Create: `core/match/RommCatalog.kt`, `core/match/CatalogSync.kt`, `core/match/Matcher.kt`, `core/match/MatchAnswers.kt`
- Test: `coreTest/match/MatcherTest.kt`, `coreTest/match/CatalogSyncTest.kt`

**Interfaces:**

- Consumes: `RommClient`, `CatalogRom`, `RommPlatform` (Task 7), `LocalGame`, `LibraryScanner.ensureHashes` (Task 10), `JsonFileStore` (Task 8).
- Produces:
  - `class RommCatalog(roms: List<CatalogRom>)` with `fun byHash(hashes: FileHashes): List<CatalogRom>` and `fun byTitleId(platform: String, titleId: String): List<CatalogRom>`; platform slugs compared through `PlatformSlugs.same(a, b)` (`ngc`, `gc` and `gamecube` are one; `n3ds` and `3ds`; `ps` and `psx`).
  - `class CatalogSync(client: RommClient, store: JsonFileStore<CatalogCache>)` with `suspend fun refresh(platforms: Set<String>): RommCatalog` (all pages of 500) and `fun cached(): RommCatalog`.
  - `sealed interface MatchResult { data class Matched(val rom: CatalogRom, val by: MatchedBy); data class Several(val candidates: List<CatalogRom>); data object NotInRomm }`, `enum class MatchedBy { HASH, ID, ANSWER }`.
  - `class Matcher(ensureHashes: (LocalGame) -> LocalGame)` with `fun match(game: LocalGame, catalog: RommCatalog, answers: MatchAnswers): MatchResult`.
  - `@Serializable data class MatchAnswers(val byPath: Map<String, Int?>)` (`null` means the player said "It's not in RomM").

Order: a stored answer; then a hash match (one ROM, or several ROMs with the same hash: `Several`); then the ID (`titleId` on the same platform: one gives `Matched(ID)`, several give `Several`); if the file had no hashes and the ID gave nothing or several, hash it with `ensureHashes` and try the hash again; otherwise `NotInRomm`.

- [ ] **Step 1: Write the failing tests**

`MatcherTest`: `answerWins`, `answerNotInRomm`, `hashMatches`, `sameHashTwiceIsSeveral`, `idMatchesOnSamePlatform`, `idOnOtherPlatformDoesNotMatch`, `otherRegionDoesNotMatch` (`GSHP` local, `GSHE` in RomM), `twoRomsWithIdIsSeveral`, `largeFileHashedOnlyWhenIdFails` (`ensureHashes` called once, then a hash match), `nothingIsNotInRomm`, `platformAliasesMatch`.
`CatalogSyncTest` (fake client): `readsAllPages`, `onlyRequestedPlatforms`, `cachedSurvivesRestart`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*match*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass**

Run: `./gradlew :core:test --tests '*match*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/core
git commit -m "feat(match): match local games to RomM by hash, then ID"
```

---

### Task 12: Backup engine

**Files:**

- Create: `core/backup/SaveSnapshot.kt`, `core/backup/QuietWaiter.kt`, `core/backup/BackupPlanner.kt`, `core/backup/BackupRunner.kt`, `core/backup/SyncRecords.kt`, `core/backup/CardTitles.kt`
- Test: `coreTest/backup/QuietWaiterTest.kt`, `coreTest/backup/BackupPlannerTest.kt`, `coreTest/backup/BackupRunnerTest.kt`, `coreTest/backup/CardTitlesTest.kt`

**Interfaces:**

- Consumes: `EmulatorDefinition`, `StateRule` (Task 2); `FileEntry` (Task 3); `RommClient`, `SaveUpload`, `StateUpload`, `RommException` (Task 7); `Settings`, `JsonFileStore` (Task 8); `SaveCollector`, `CollectRequest`, `CollectResult` (Task 9); `LocalGame` (Task 10); `MatchResult` (Task 11).
- Produces:
  - `data class SaveSnapshot(val entries: Map<String, FileEntry>)` with `fun changedSince(other: SaveSnapshot): Set<String>` (added, removed, or size or mtime differ).
  - `class QuietWaiter(snapshot: suspend () -> SaveSnapshot, sleep: suspend (Long) -> Unit, quietMs: Long = 2_000, maxWaitMs: Long = 60_000)` with `suspend fun await(): SaveSnapshot`: takes a snapshot, sleeps `quietMs`, takes another, repeats while they differ, returns the last one; after `maxWaitMs` it returns the latest snapshot.
  - `data class GameTarget(val game: LocalGame, val romId: Int, val contentPath: String)`; `data class BackupPlan(val collect: List<GameTarget>, val states: List<StateTarget>)`; `data class StateTarget(val target: GameTarget, val slot: Int, val path: String, val sha256: String)`.
  - `object BackupPlanner { fun plan(definition: EmulatorDefinition, targets: List<GameTarget>, located: Map<String, List<String>>, now: SaveSnapshot, records: SyncRecords, stateHash: (String) -> String): BackupPlan }`: a target is collected when it has no record yet and `located` is non-empty, or when any of its located paths changed since the record's snapshot; a state file is planned when its SHA-256 differs from the record's.
  - `@Serializable data class SyncRecords(val games: Map<String, GameRecord>, val sigilState: Map<String, String>)`; `games` and the planner's `located` are keyed by the local game's path: `GameRecord(romId: Int, snapshot: Map<String, FileEntry>, contentHash: String?, uploadedAtMs: Long?, stateHashes: Map<Int, String>, lastError: String?)`; `sigilState` keyed by `<platform>/<layout>`, base64.
  - `class BackupRunner(collector: SaveCollector, client: RommClient, records: JsonFileStore<SyncRecords>, settings: () -> Settings, emulatorVersion: (String) -> String, tempDir: File, now: () -> Long)` with `suspend fun run(definition: EmulatorDefinition, plan: BackupPlan, saveRoot: String, listing: List<String>, options: Map<String, String>): BackupOutcome`; `sealed interface BackupOutcome { data class Done(val uploaded: Int, val unchanged: Int); data object SignedOut; data class Retry(val reason: String); data class NeedsProfile(val profiles: List<String>) }`.
  - `object CardTitles { fun contentPathFor(target: GameTarget, cardIds: (String) -> List<String>, cards: List<String>): String? }` for definitions with `cardsNamedByTitle`: picks the card `memcards/<title>_1.mcd` whose IDs include the game's title ID and returns `<title>.cue`.

Runner rules: refuse to start unless `settings().backupStarted` and a device ID are set. For each planned game, in order: collect with the stored `sigilState` for its platform and layout; `NoSaves` skips it; `Collected(changed = false)` updates the snapshot only; `Collected(changed = true)` uploads with `SaveUpload(slot = deviceName, keep = settings().keepVersions)` and only after a 2xx stores the new `sigilState`, snapshot, content hash and time; `Refused("UNCOLLECTED")` moves the game to the back of the queue once per run, and a game still refused after a full pass without progress keeps `lastError`; `Refused("AMBIGUOUS")` returns `NeedsProfile`. Then each planned state uploads and records its hash. `Unauthorized` stops the run at once and returns `SignedOut`; `Unreachable` or `Http` 5xx returns `Retry` without touching any record of the game in flight; other `Http` codes set `lastError` for that game and continue.

- [ ] **Step 1: Write the failing tests**

`QuietWaiterTest`: `returnsWhenStable`, `quietWaitRestartsWhenAFileChanges` (snapshots A, B, B: two sleeps, returns B), `givesUpAfterMaxWait`.
`BackupPlannerTest`: `firstRunCollectsGamesWithSaves`, `firstRunSkipsGamesWithoutSaves`, `unchangedPathsAreSkipped`, `changedPathIsCollected`, `sharedCardChangeCollectsEveryGameOnIt`, `stateWithNewHashIsPlanned`, `stateWithSameHashIsNot`, `stateOfOtherGameIsIgnored`.
`BackupRunnerTest` (fake collector and client): `uploadsChangedUnitWithDeviceSlotAndKeep`, `unchangedUnitIsNotUploaded`, `sigilStateStoredOnlyAfterUpload`, `failedUploadKeepsTheRecordAndAsksForRetry` (client throws `Unreachable`: record unchanged, `Retry` returned), `unauthorizedStopsTheRunAndMarksSignedOut` (second game never collected), `uncollectedRetriesAfterOthers`, `ambiguousAsksForProfile`, `clientErrorRecordsAndContinues`, `notStartedWithoutBackupStarted`, `statesUploadAfterSaves`.
`CardTitlesTest`: `findsCardWithGamesSerial`, `noCardGivesNull`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*backup*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass**

Run: `./gradlew :core:test --tests '*backup*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/core
git commit -m "feat(backup): upload changed saves and save states after a quiet wait"
```

---

### Task 13: Watching, work and notifications

**Files:**

- Create: `core/status/StatusModel.kt`
- Create: `app/work/SyncEmulatorWorker.kt`, `app/work/PeriodicCheckWorker.kt`, `app/work/StartHelperWorker.kt`, `app/work/WakeReceiver.kt`, `app/work/SyncGraph.kt`, `app/service/SyncStatusService.kt`, `app/service/Notifier.kt`, `app/SaveHallaApp.kt`
- Modify: `android/app/src/main/AndroidManifest.xml`
- Test: `coreTest/status/StatusModelTest.kt`, `appDevice/work/WakeDeviceTest.kt`

**Interfaces:**

- Consumes: `HelperLauncher` (Task 6), `HelperSession.events`, `CloseDetector` (Tasks 3, 4), `QuietWaiter`, `BackupPlanner`, `BackupRunner` (Task 12), `LibraryScanner` (Task 10), `CatalogSync`, `Matcher` (Task 11), `AccountRepository`, `Settings` (Task 8), `SaveCollector` (Task 9).
- Produces:
  - `data class StatusInput(val helperRunning: Boolean, val signedOut: Boolean, val uploading: List<String>, val waiting: Int, val needsAnswer: Int, val anythingUploaded: Boolean)`; `sealed interface Summary { data object AllInRomm; data class Uploading(val games: List<String>); data class NeedsAnswer(val count: Int); data class Waiting(val count: Int); data object HelperStopped; data object SignedOut; data object Empty }`; `object StatusModel { fun summary(input: StatusInput): Summary }` with priority signed out, helper stopped, needs an answer, uploading, waiting, empty, all in RomM.
  - `SyncGraph` builds the object graph once per process (manual wiring, no DI library).
  - `SyncEmulatorWorker` (input `package`): expedited, `NetworkType.CONNECTED`, exponential back-off from 30 s; resolves the definition and save root, refreshes the library and catalog when older than 24 h, matches, asks the helper to `Walk` the save root, runs `QuietWaiter`, `BackupPlanner`, `BackupRunner`; maps `Retry` to `Result.retry()`, `SignedOut` to `AccountRepository.markSignedOut()` plus a notification. On Android 11 its `getForegroundInfo` shows `notif_expedited`.
  - `PeriodicCheckWorker`: every 6 h, enqueues `SyncEmulatorWorker` for each watched emulator that has no running process (from the helper's last events).
  - `WakeReceiver`: not exported; enqueues `SyncEmulatorWorker` for the `package` extra.
  - `SyncStatusService`: foreground service, type `specialUse` (subtype "Shows whether emulator saves are in RomM while the root helper watches emulators"), runs when `notification == ALWAYS`; holds the helper session, feeds `CloseDetector` (ticks every 5 s), enqueues work on close, and updates the ongoing notification from `StatusModel`.
  - `Notifier` with channels `status` (`channel_status`, low importance) and `attention` (`channel_attention`, default importance); `fun attention(kind: AttentionKind, game: String?)` for `HELPER_STOPPED`, `SIGNED_OUT`, `WHICH_GAME`, `UPLOAD_FAILED`.
  - With `WHEN_NEEDED`, no service runs; the helper wakes the app through `WakeReceiver`.

- [ ] **Step 1: Write the failing tests**

`StatusModelTest`: one test per summary, plus `signedOutBeatsEverything`, `helperStoppedBeatsNeedsAnswer`, `emptyBeforeFirstUpload`.
`WakeDeviceTest`: sending the `EMULATOR_CLOSED` broadcast as root (`adb shell su 0 am broadcast ...` from `scripts/device-test.sh`) enqueues one `SyncEmulatorWorker` for that package (checked through `WorkManager.getWorkInfosByTag`).

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*status*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Workers, receivers, service and `Notifier` are `@DeviceOnly`; their decisions live in core classes already tested.

- [ ] **Step 4: Run them to see them pass**

Run: `./gradlew :core:test --tests '*status*'` and `scripts/check-android.sh device`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(work): upload when an emulator closes and show the sync state"
```

---

### Task 14: Theme, shell and the status screen

**Files:**

- Create: `app/ui/theme/Tokens.kt`, `app/ui/theme/Theme.kt`, `app/ui/theme/Type.kt`, `android/app/src/main/res/font/figtree_light.ttf`, `figtree_regular.ttf`, `figtree_medium.ttf`, `android/app/src/main/assets/licenses/Figtree-OFL.txt`
- Create: `app/ui/shell/AppShell.kt`, `app/ui/shell/ButtonLegend.kt`, `app/ui/status/StatusScreen.kt`, `app/ui/status/SlotMeter.kt`, `app/ui/status/StatusViewModel.kt`
- Create: `core/status/StatusRows.kt`
- Modify: `android/app/src/main/res/values/strings.xml`
- Test: `coreTest/status/StatusRowsTest.kt`, `appDevice/ui/StatusScreenDeviceTest.kt`

**Interfaces:**

- Consumes: `StatusModel`, `Summary` (Task 13), `SyncRecords`, `GameRecord` (Task 12), `MatchResult` (Task 11).
- Produces:
  - `object Tokens` with the Memory card colours: ground `#0A0C24`, rail `#070818`, surface `#121540`, surface high `#171B48`, selected `#1C2160`, divider `#1C2050`, outline `#2E3370`, outline variant `#262B66`, focus slot `#3A3F80`, empty slot dashed `#6A6FA8`, text `#E8EAFF`, text secondary `#A9ADD6`, link `#8FA4FF`, link pressed `#B8C5FF`, primary `#5C7CFF`, needs answer `#FFC86B`, error `#FFB4AB`.
  - `Type`: Figtree Light for headings over Roboto for body, as the canvas.
  - `AppShell`: navigation rail (Status, Games, Emulators, Settings), D-pad and touch focus, `ButtonLegend` along the bottom (`legend_open`, `legend_answer_next`, `legend_upload_now` with A, X, Y).
  - `SlotMeter(device: SlotState, romm: SlotState)`: two slots with an arrow; a filled slot in primary, an empty one with a 1.5 dp dashed `#6A6FA8` outline, a waiting RomM slot outlined in primary, an error in error colour, needs-answer in amber.
  - `data class StatusRow(val title: String, val emulator: String, val kind: RowKind, val atMs: Long?, val retryAtMs: Long?)`; `enum class RowKind { UPLOADED, UPLOADING, WAITING, FAILED, NOT_IN_ROMM, WHICH_GAME }`; `object StatusRows { fun from(records: SyncRecords, matches: Map<String, MatchResult>, running: Set<String>, now: Long): Pair<List<StatusRow>, List<StatusRow>> }` (needs an answer first, then the 20 most recent).
  - `StatusScreen`: summary sentence (from `Summary`), the "Needs an answer" section, the "Recent" list with meters, and the right-hand column for the focused game (`focus_platform`, both slots with time and version count, the contents line, the match line, "Upload now"). "Upload now" and the Y button enqueue `SyncEmulatorWorker` for the focused game's emulator; the version count comes from `RommClient.saves(romId, slot)` when the game gets focus.

- [ ] **Step 1: Write the failing tests**

`StatusRowsTest`: `needsAnswerFirst`, `recentNewestFirstCappedAt20`, `waitingWhenRetryPending`, `failedCarriesRetryTime`, `uploadingWhileRunning`.
`StatusScreenDeviceTest` (Compose test rule, fixed `StatusInput` and rows): `showsSummarySentence` (`status_all_in_romm`), `needsAnswerRowUsesAmber` (semantics property `NeedsAnswer`), `dpadMovesFocusDownTheList`, `legendShowsThreeButtons`, `fontScale2xKeepsSummaryVisible`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*StatusRows*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Read `reference/craft-floor.md` of the Impeccable skill before the first UI edit, and the status brief. Add the Status, shell and notification strings from the Copy section.

- [ ] **Step 4: Run them to see them pass, and look**

Run: `./gradlew :core:test --tests '*StatusRows*'` and `scripts/check-android.sh device`
Expected: PASS. Then take screenshots on a 960×540 dp emulator display and compare with the "Chosen: Memory card" artboard; fix what differs before moving on.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(ui): add the theme, navigation and status screen"
```

---

### Task 15: Games, Emulators, Settings and "Which game is this?"

**Files:**

- Create: `app/ui/games/GamesScreen.kt`, `app/ui/games/WhichGameScreen.kt`, `app/ui/emulators/EmulatorsScreen.kt`, `app/ui/settings/SettingsScreen.kt`, and a view model per screen
- Create: `core/emulators/InstalledEmulators.kt`, `core/games/GameList.kt`
- Create: `android/app/src/main/res/drawable/ic_kofi.xml` (Simple Icons' Ko-fi cup, CC0-1.0, filled with Ko-fi's brand colour `#FF6433`)
- Modify: `strings.xml`
- Test: `coreTest/emulators/InstalledEmulatorsTest.kt`, `coreTest/games/GameListTest.kt`, `appDevice/ui/ScreensDeviceTest.kt`

**Interfaces:**

- Consumes: `DefinitionLoader` (Task 2), `LibraryIndex` (Task 10), `MatchResult`, `MatchAnswers` (Task 11), `Settings`, `AccountRepository` (Task 8), `HelperLauncher` (Task 6), `SaveCollector.profiles` (Task 9).
- Produces:
  - `data class EmulatorRow(val definition: EmulatorDefinition?, val pkg: String, val name: String, val version: String, val gameCount: Int, val saveRoot: String?, val watched: Boolean, val profiles: List<String>)`; `object InstalledEmulators { fun rows(installed: Map<String, String>, catalogNames: Map<String, String>, definitions: List<EmulatorDefinition>, settings: Settings, games: Map<String, Int>): Pair<List<EmulatorRow>, List<EmulatorRow>> }` (supported, then installed emulators from muninn's catalog without a definition).
  - `enum class GameFilter { ALL, NEEDS_ANSWER, NOT_IN_ROMM }`; `object GameList { fun rows(index: LibraryIndex, matches: Map<String, MatchResult>, filter: GameFilter): List<GameRow> }` grouped by emulator.
  - `WhichGameScreen(path, candidates)`: candidate cards side by side (name, platform, regions, revision, RomM file name), "It's not in RomM", "Decide later"; picking stores the answer in `MatchAnswers` and returns to the list.
  - `SettingsScreen` rows in this order: Sync mode (static, "Backup only"), Notification, Keep previous versions, Start at boot, Game folders, RomM account, Helper card with Restart helper, and last the Ko-fi row: `ic_kofi` (decorative, no content description), `settings_support` with `settings_support_help`, opening `https://ko-fi.com/theprismsystem` with `ACTION_VIEW`; when no app can open it, the row shows `err_no_browser`.

The emulator catalog names come from a copy of muninn's `catalog/players.json` (`id`, `name`, `packages`) at `android/core/src/main/resources/emulators/catalog.json` (MIT, same owner).

- [ ] **Step 1: Write the failing tests**

`InstalledEmulatorsTest`: `supportedFirst`, `unsupportedInstalledListed`, `notInstalledHidden`, `watchedFromSettings`, `profilesShownOnlyWhenSeveral`.
`GameListTest`: `filtersNeedsAnswer`, `filtersNotInRomm`, `groupsByEmulator`, `sortsByName`.
`ScreensDeviceTest`: `pickingACandidateStoresTheAnswer`, `notInRommStoresNull`, `notificationOptionShowsItsHelpText`, `signOutAsksFirstAndNamesTheConsequence`, `emptyGamesShowsAddFolder`, `kofiRowOpensTheKofiPage` (an intent for `https://ko-fi.com/theprismsystem` is sent, checked with Espresso Intents).

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*emulators*' --tests '*games*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass, and look**

Run: `./gradlew :core:test --tests '*emulators*' --tests '*games*'` and `scripts/check-android.sh device`
Expected: PASS; screenshots match the Settings and Which game artboards.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(ui): add the games, emulators and settings screens"
```

---

### Task 16: First setup

**Files:**

- Create: `app/ui/setup/SetupFlow.kt`, `app/ui/setup/SignInStep.kt`, `app/ui/setup/HelperStep.kt`, `app/ui/setup/GamesStep.kt`, `app/ui/setup/EmulatorsStep.kt`, `app/ui/setup/StartStep.kt`, `app/ui/setup/SetupViewModel.kt`, `app/ui/setup/Qr.kt`
- Create: `core/setup/SetupState.kt`, `core/setup/TreeUriPath.kt`
- Modify: `strings.xml`, `AndroidManifest.xml` (`MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES` is not used: `<queries>` lists every definition and catalog package)
- Test: `coreTest/setup/SetupStateTest.kt`, `coreTest/setup/TreeUriPathTest.kt`, `appDevice/ui/SetupDeviceTest.kt`

**Interfaces:**

- Consumes: `ServerCheck`, `DeviceSignIn`, `AccountRepository` (Task 8), `HelperLauncher`, `LaunchResult` (Task 6), `InstalledEmulators` (Task 15), `Settings`.
- Produces:
  - `enum class SetupStep { SIGN_IN, HELPER, GAMES, EMULATORS, START, DONE }`; `object SetupState { fun next(settings: Settings, signedIn: Boolean, helperRunning: Boolean, filesAccess: Boolean): SetupStep }` (the first step not yet satisfied; `DONE` once `backupStarted`).
  - `object TreeUriPath { fun toPath(treeUri: String): String? }` for `content://com.android.externalstorage.documents/tree/primary%3AROMs` (`/storage/emulated/0/ROMs`) and `.../tree/1234-ABCD%3AGames%2FPS2` (`/storage/1234-ABCD/Games/PS2`); other providers give null.
  - `Qr.bitmap(text: String, sizePx: Int)` with ZXing `QRCodeWriter`.
  - The device name registered at sign-in is `Settings.Global.DEVICE_NAME`, else `Build.MODEL`.
  - "Start backing up" sets `backupStarted = true`, enqueues one `SyncEmulatorWorker` per watched emulator and starts `SyncStatusService` when the notification mode is `ALWAYS`.

- [ ] **Step 1: Write the failing tests**

`SetupStateTest`: `startsAtSignIn`, `helperAfterSignIn`, `gamesNeedsAccessAndAFolder`, `emulatorsNeedsOneWatched`, `startLast`, `doneAfterStart`, `signedOutReturnsToSignIn`.
`TreeUriPathTest`: `primaryVolume`, `sdCardWithSubfolders`, `otherProviderIsNull`, `decodesSpacesAndUnicode`.
`SetupDeviceTest` (fake sign-in and launcher): `addressErrorsUseCopy` (unreachable, not RomM, too old), `codeAndQrShown`, `expiredOffersNewCode`, `noRootMessage`, `deniedMessage`, `startButtonOnlyOnLastStep`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*setup*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to see them pass**

Run: `./gradlew :core:test --tests '*setup*'` and `scripts/check-android.sh device`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android
git commit -m "feat(ui): add first setup with RomM device sign-in"
```

---

### Task 17: End to end with a stand-in emulator, and the docs

**Files:**

- Create: `android/fake-emulator/` (a debug-only app `io.github.theprismsystem.savehalla.fakeemulator` that, when opened, writes `files/GC/USA/Card A/01-GSHE-SaveHalla.gci` with new bytes and `files/StateSaves/GSHE01.s01` under its own `Android/data`, then finishes)
- Create: `android/app/src/debug/assets/emulators/fake.json` (layout `dolphin_standalone`, the Dolphin state rule, save root `{android_data}/files`), passed to `DefinitionLoader.loadAll(extra)` by debug builds only
- Create: `appDevice/EndToEndDeviceTest.kt`, `docs/how-it-works.md`, `docs/emulators.md`
- Modify: `README.md`, `scripts/device-test.sh`, `android/settings.gradle.kts`

**Interfaces:**

- Consumes: everything above; the RomM test server from Task 7, reached from the emulator at `10.0.2.2:18090`.

- [ ] **Step 1: Write the failing end-to-end test**

`EndToEndDeviceTest`: with the test server up and the synthetic `SaveHalla Disc (USA).iso` placed in a game folder on the emulator, sign in with a device code approved through the API, add the folder, watch the stand-in emulator, press "Start backing up", open and close the stand-in emulator, then poll RomM for up to 60 s: one save for the test game in slot `<device name>` with emulator `dolphin_standalone`, one state named `GSHE01.s01`, and the status screen showing `status_all_in_romm`.

- [ ] **Step 2: Run it to see it fail, then fix what it shows**

Run: `scripts/romm-test-server.sh up && scripts/check-android.sh device; scripts/romm-test-server.sh down`
Expected: first run FAIL at the first missing piece; after the fixes, PASS.

- [ ] **Step 3: Write the docs**

README (what it does, root needed, supported emulators, how to install from releases, the licence lines for sigil, Figtree, libsu and the Ko-fi icon from Simple Icons), `docs/how-it-works.md` (helper, starters, safety rules, what is sent to RomM), `docs/emulators.md` (each definition: packages, save root, states, sources). Run each through the humanizer skill in file mode.

- [ ] **Step 4: Run every check**

Run: `scripts/check-android.sh all && scripts/check-android.sh integration && scripts/check-android.sh device && scripts/check-base.sh && scripts/check-shell.sh`
Expected: all exit 0.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "test: back up a stand-in emulator's save end to end"
```

---

## Copy

All Phase 1 strings, after Impeccable's clarify pass and the full humanizer pass. Glossary: "save" is an in-game save, "save state" a state slot, "saves" both; "in RomM" is the outcome and "upload" the action; "helper" (first time "root helper"); "needs an answer" only for a choice the player makes. `%1$s` style placeholders; plurals as `<plurals>`.

```xml
<string name="app_name">SaveHalla</string>
<string name="nav_status">Status</string>
<string name="nav_games">Games</string>
<string name="nav_emulators">Emulators</string>
<string name="nav_settings">Settings</string>
<string name="this_thor">This Thor</string>
<string name="this_device">This device</string>
<string name="romm">RomM</string>

<!-- Status: summary sentence -->
<string name="status_all_in_romm">Every save is in RomM.</string>
<string name="status_uploading_one">Uploading %1$s.</string>
<plurals name="status_uploading_many"><item quantity="other">Uploading %d games.</item></plurals>
<plurals name="status_needs_answer"><item quantity="one">One game needs an answer.</item><item quantity="other">%d games need an answer.</item></plurals>
<plurals name="status_waiting"><item quantity="one">RomM can\'t be reached. One upload is waiting.</item><item quantity="other">RomM can\'t be reached. %d uploads are waiting.</item></plurals>
<string name="status_helper_stopped">The helper isn\'t running, so closed games aren\'t uploaded.</string>
<string name="status_signed_out">RomM didn\'t accept this device\'s sign-in. Sign in again to keep uploading.</string>
<string name="status_empty">Nothing uploaded yet. Close a game in a watched emulator and its saves go to RomM.</string>
<string name="action_start_helper">Start helper</string>
<string name="action_sign_in">Sign in</string>
<string name="status_needs_header">Needs an answer</string>
<string name="status_recent_header">Recent</string>
<string name="status_col_game">Game</string>
<string name="status_col_slots">%1$s · RomM</string>
<plurals name="row_which_game"><item quantity="other">%d RomM games match · pick one</item></plurals>
<string name="row_uploaded">%1$s · uploaded %2$s</string>
<string name="row_uploading">%1$s · uploading</string>
<string name="row_waiting">%1$s · waiting for RomM</string>
<string name="row_failed">%1$s · upload failed, trying again at %2$s</string>
<string name="row_not_in_romm">%1$s · not in RomM</string>
<string name="focus_platform">%1$s · %2$s</string>
<plurals name="slot_versions"><item quantity="one">%d version</item><item quantity="other">%d versions</item></plurals>
<string name="slot_empty">No copy</string>
<string name="focus_contents_save">In-game save from %1$s %2$s.</string>
<plurals name="focus_contents_states"><item quantity="one">Save state in slot %s.</item><item quantity="other">Save states in slots %s.</item></plurals>
<string name="focus_copies_match">The copies match.</string>
<string name="focus_copy_waiting">This copy hasn\'t reached RomM yet.</string>
<string name="action_upload_now">Upload now</string>
<string name="legend_open">Open</string>
<string name="legend_answer_next">Answer next</string>
<string name="legend_upload_now">Upload now</string>
<string name="last_check">Last check with RomM %s</string>

<!-- Games -->
<string name="games_filter_all">All</string>
<string name="games_filter_needs_answer">Needs an answer</string>
<string name="games_filter_not_in_romm">Not in RomM</string>
<string name="games_empty">No games found yet. Add the folders that hold your games.</string>
<string name="games_empty_needs_answer">No games need an answer.</string>
<string name="games_empty_not_in_romm">Every game is in RomM.</string>
<string name="action_add_folder">Add folder</string>
<string name="game_matched_by_file">Matched by file</string>
<string name="game_matched_by_id">Matched by game ID %s</string>
<string name="game_matched_by_answer">Matched by your answer</string>
<string name="game_not_in_romm_detail">RomM has no game with this file or ID. Its saves stay on this device.</string>

<!-- Which game is this? -->
<string name="which_title">Which game is this?</string>
<string name="which_body">More than one RomM game matches %s. Pick the one this file is.</string>
<string name="which_candidate_detail">%1$s · %2$s</string>
<string name="which_pick">Pick</string>
<string name="which_not_in_romm">It\'s not in RomM</string>
<string name="which_later">Decide later</string>

<!-- Emulators -->
<plurals name="emu_row_detail"><item quantity="one">Version %1$s · %2$d game</item><item quantity="other">Version %1$s · %2$d games</item></plurals>
<string name="emu_saves_in">Saves in %s</string>
<string name="emu_watch">Watch %s</string>
<string name="emu_profile">Which profile\'s saves to upload</string>
<string name="emu_unsupported_header">Not supported yet</string>
<string name="emu_unsupported_detail">SaveHalla doesn\'t know where %s keeps its saves yet.</string>
<string name="emu_none_installed">No supported emulators are installed.</string>

<!-- Settings -->
<string name="settings_mode">Sync mode</string>
<string name="settings_mode_value">Backup only</string>
<string name="settings_mode_help">Uploads saves to RomM and never changes saves on this device.</string>
<string name="settings_notification">Notification</string>
<string name="settings_notification_always">Always show</string>
<string name="settings_notification_when_needed">Only when needed</string>
<string name="settings_notification_always_help">Shows whether every save is in RomM.</string>
<string name="settings_notification_when_needed_help">Stays silent unless something needs you.</string>
<string name="settings_versions">Keep previous versions</string>
<string name="settings_versions_off">Off</string>
<string name="settings_versions_last">Last %d</string>
<string name="settings_versions_help">RomM keeps the last %d saves of each game.</string>
<string name="settings_versions_off_help">RomM keeps only the newest save of each game.</string>
<string name="settings_start_at_boot">Start at boot</string>
<string name="settings_start_at_boot_help">Starts the helper after every restart.</string>
<string name="settings_game_folders">Game folders</string>
<string name="action_remove_folder">Remove %s</string>
<string name="settings_account">RomM account</string>
<string name="settings_signed_in">Signed in to %s</string>
<string name="action_sign_out">Sign out</string>
<string name="sign_out_title">Sign out of RomM?</string>
<string name="sign_out_body">Uploads stop until you sign in again. Saves already in RomM stay there.</string>
<string name="action_cancel">Cancel</string>
<string name="helper_running">Helper running</string>
<string name="helper_stopped">Helper stopped</string>
<plurals name="helper_detail"><item quantity="one">Started by %1$s at %2$s. It watches %3$d emulator and accepts requests from this app only.</item><item quantity="other">Started by %1$s at %2$s. It watches %3$d emulators and accepts requests from this app only.</item></plurals>
<string name="starter_thor">the Thor\'s root service</string>
<string name="starter_su">su</string>
<string name="settings_root_from">Root from</string>
<string name="root_thor">Thor root service</string>
<string name="root_su">Root manager (su)</string>
<string name="action_restart_helper">Restart helper</string>
<string name="settings_uploads_today">Uploads today</string>
<string name="settings_last_check">Last check</string>
<string name="settings_support">Support SaveHalla on Ko-fi</string>
<string name="settings_support_help">Opens ko-fi.com/theprismsystem in your browser.</string>
<string name="err_no_browser">No browser is installed to open ko-fi.com/theprismsystem.</string>

<!-- First setup -->
<string name="setup_intro">SaveHalla uploads your emulators\' saves to RomM when you close a game.</string>
<string name="setup_signin_title">Sign in to RomM</string>
<string name="field_server_label">RomM address</string>
<string name="field_server_help">The address you open RomM at in a browser.</string>
<string name="action_continue">Continue</string>
<string name="err_unreachable">Couldn\'t reach %s. Check the address and that this device is online.</string>
<string name="err_not_romm">%s doesn\'t look like a RomM server.</string>
<string name="err_old_romm">This RomM is version %s. SaveHalla needs 5.5 or later.</string>
<string name="device_code_title">Approve this device</string>
<string name="device_code_body">On a phone or computer signed in to RomM, open %s and enter this code.</string>
<string name="device_code_scan">Or scan this code with your phone.</string>
<string name="device_code_qr_label">QR code that opens the approval page</string>
<string name="device_code_waiting">Waiting for approval</string>
<string name="device_code_expired">The code expired.</string>
<string name="action_new_code">Get a new code</string>
<string name="device_code_denied">RomM turned down this device.</string>
<string name="action_try_again">Try again</string>
<string name="setup_helper_title">Start the root helper</string>
<string name="setup_helper_body">Emulators keep their saves where other apps can\'t read them. The helper reads them with root and takes requests from SaveHalla only.</string>
<string name="action_start_thor">Start with the Thor\'s root service</string>
<string name="action_start_su">Start with root (su)</string>
<string name="helper_no_root">SaveHalla can\'t find root on this device. It needs Magisk, KernelSU, APatch or a Thor\'s root service.</string>
<string name="helper_denied">Root access was denied. Allow SaveHalla in your root manager, then try again.</string>
<string name="helper_no_reply">The helper didn\'t answer within 10 seconds.</string>
<string name="setup_games_title">Your games</string>
<string name="setup_games_access">SaveHalla reads your game files to tell which RomM game each one is. It never changes them.</string>
<string name="action_allow_files">Allow access to files</string>
<string name="setup_games_folders">Add the folders that hold your games. Subfolders are included.</string>
<string name="err_folder_location">SaveHalla can\'t use that location. Pick a folder on this device\'s storage or SD card.</string>
<string name="setup_emulators_title">Pick emulators</string>
<string name="setup_emulators_body">SaveHalla uploads saves from the emulators you turn on here.</string>
<string name="setup_start_title">Start backing up</string>
<string name="setup_start_body">When you close a game, SaveHalla uploads the saves and save states that changed. It never changes saves on this device.</string>
<string name="action_start_backing_up">Start backing up</string>

<!-- Notifications -->
<string name="channel_status">Sync status</string>
<string name="channel_status_desc">Shows whether every save is in RomM.</string>
<string name="channel_attention">Needs you</string>
<string name="channel_attention_desc">Answers SaveHalla needs and problems that stop uploads.</string>
<string name="notif_all_in_romm">Every save is in RomM</string>
<string name="notif_uploading">Uploading %s</string>
<string name="notif_waiting">Waiting for RomM</string>
<string name="notif_helper_stopped_title">Helper stopped</string>
<string name="notif_helper_stopped_text">Closed games aren\'t uploaded. Tap to start it.</string>
<string name="notif_signed_out_title">Sign in to RomM again</string>
<string name="notif_signed_out_text">RomM didn\'t accept this device\'s sign-in, so uploads stopped.</string>
<string name="notif_which_title">Which game is this?</string>
<string name="notif_which_text">Pick the RomM game for %s.</string>
<string name="notif_failed_title">Couldn\'t upload %s</string>
<string name="notif_failed_text">RomM answered: %s. SaveHalla will try again.</string>
<string name="notif_expedited">Uploading saves to RomM</string>
```
