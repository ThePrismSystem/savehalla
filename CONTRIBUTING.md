# Contributing to SaveHalla

Use the bug report form in
[Issues](https://github.com/ThePrismSystem/savehalla/issues/new/choose) to report a bug. For questions
and feature ideas, use [Discussions](https://github.com/ThePrismSystem/savehalla/discussions). Report
a security problem privately, as [SECURITY.md](SECURITY.md) explains.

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

CI refuses a pull request if tests cover less than 90% of the lines that it changes. It also refuses
the pull request if the coverage of a module is less than 80%.
