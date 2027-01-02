# Contributing to SaveHalla

Use the bug report form in
[Issues](https://github.com/ThePrismSystem/savehalla/issues/new/choose) to report a bug. For questions
and feature ideas, use [Discussions](https://github.com/ThePrismSystem/savehalla/discussions). Report
a security problem privately, as [SECURITY.md](SECURITY.md) explains. The
[code of conduct](CODE_OF_CONDUCT.md) applies in all of these places.

## Pull requests

All changes go to `main` through pull requests. A pull request merges with a merge commit, after all
checks pass.

- Make your branch from `main`. Name it `type/short-description`, for example `fix/pull-timeout`.
- Write the commit subjects and the pull request title in the
  [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/) format, for example
  `fix: keep the old save when a pull fails`. CI checks both, because the merge commit uses the
  title.
- Sign your commits. `main` refuses commits without a signature.
- Complete the pull request template. Include the tests that cover the change.
- If a player can notice the change, add a line to [CHANGELOG.md](CHANGELOG.md) below Unreleased. The
  [Development](README.md#development) section of the README explains the format.

Before you push, run the scripts that the Development section lists. It also gives the tools that they
need. All of CI's checks except four use these scripts. The four are CodeQL, the fuzz tests, the link
check and the Gradle wrapper check, which run only in CI.

## Tests

New behavior and bug fixes must have tests. Write the test first, and make sure that it fails without
the change. For a bug, the test must reproduce the bug.

Put each test where it can see the behavior:

- For logic, write a unit test. Put it in `android/core` if it does not need Android, and in
  `android/app` if it does.
- For code that communicates with RomM, also write an integration test in
  `android/core/src/integrationTest`. These tests run against RomM 5.5.2 in Docker.
- For code that needs root, the helper or a real emulator, write an instrumented test in
  `android/app/src/androidTest`.
- For a change to a script in `scripts/`, write a bats test in `tests/`.

Code that reads input from outside, such as the helper's messages and emulator settings files, has
fuzz targets. These are in
`android/core/src/test/kotlin/io/github/theprismsystem/savehalla/core/fuzz`. If you add code of this
type, add a fuzz target for it.

Coverage leaves out Compose code and code with the `@DeviceOnly` annotation, which runs only on a device. Do
not put decisions in this code. Put them in `android/core`, where a unit test can reach them. These tests
in `android/app/src/androidTest` cover the packages with `@DeviceOnly` code:

| Package | Tests |
|---|---|
| `account` | `account` |
| `files`, `sigil` | `sigil` |
| `helper` | `helper` |
| `launch` | `launch`, and `TwoWayEndToEndDeviceTest` in `e2e` |
| `service`, `work` | `service`, `work` and `e2e` |
| `start` | `start` |
| `update` | `update` |

CI refuses a pull request if tests cover less than 90% of the lines that it changes. It also refuses
the pull request if the coverage of a module is less than 80%.

## Add an emulator

Each emulator has one JSON file in `android/core/src/main/resources/emulators/`. The fields are in
[EmulatorDefinition.kt](android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/definitions/EmulatorDefinition.kt).
Most forks need no Kotlin code.

### A fork of a supported emulator

If the fork keeps its saves in the same folders and format as the original, one short file is
sufficient. Facts that more than one emulator has are in `families/`. The file of the fork names its
family and gives only what is different. A field in the file of the fork replaces that of the family.

```json
{
  "id": "my-fork",
  "name": "My Fork",
  "family": "yuzu",
  "packages": ["org.example.my_fork"],
  "layout": "eden",
  "sources": [
    "My Fork at 1a2b3c4, src/android/app/build.gradle.kts: the app is org.example.my_fork",
    "My Fork at 1a2b3c4, src/common/fs/path_util.cpp: the save folders are those of Eden"
  ]
}
```

If the fork is only a different build of an emulator, for example a nightly version, add its package to
`packages` of that emulator.

### An emulator with its own folders or files

Read the source code of the emulator, and find:

- The package name of each build
- The systems, and the file types that it opens for each one
- The folder of the saves, and each setting that moves it. Examine folders for one game, for one profile
  and on an SD card.
- The name and the format of a save. If [argosy-sigil](https://github.com/rommapp/argosy-sigil) knows the
  format, use the name of its layout.
- The folder and the name of a save state, and which other versions can load it
- When the emulator writes the save, and if it writes the save again when it closes
- What SaveHalla cannot read

Use only facts from the source code. Do not copy code, because most emulators have the GPL and SaveHalla
has the MIT licence. For each fact, add a line to `sources` with the version, the file, and what it says.

These fields describe most emulators:

| Saves | Field |
|---|---|
| In one folder, as in a sigil layout | `saveRoot`, `saveRootFrom` |
| In folders that a setting moves, or one folder for each game | `saveFolders` |
| With the name of the game's file | `fileSaves` |
| In a format that sigil does not know | `packed` |
| In a place and a layout of their own, for one system or one game | `parts` |

### Checklist

1. Add the file, and its name to `BUILT_IN` in `DefinitionLoader.kt`. Add it to the list in
   `DefinitionLoaderTest.kt` too. If the emulator is in `catalog.json`, remove it there.
2. Add each package to `queries` in `android/app/src/main/AndroidManifest.xml`. Android hides the app
   from SaveHalla without this.
3. Add tests. The smallest is a case in `ShippedDefinitionsTest.kt`, which syncs one game with the
   default settings. Add a test for each setting that moves the saves.
4. If the layout is new in SaveHalla, add its folders to `SigilRoundTripDeviceTest.kt`.
5. If its saves can be used by a different emulator, add the layout to `SaveFamilies.kt`, and a case to
   `SaveFamiliesDeviceTest.kt`.
6. Describe the emulator in [docs/emulators.md](docs/emulators.md). Say what does not sync, and if you
   tested it on a device.
7. Add it to the table in the [README](README.md), with an asterisk if you did not test it with a real save.
   Also add it to [CHANGELOG.md](CHANGELOG.md).

Before you test with your own saves, make a copy of them.
