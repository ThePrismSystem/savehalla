# Contributing to SaveHalla

Bug reports go through the bug report form in
[Issues](https://github.com/ThePrismSystem/savehalla/issues/new/choose), and questions and
feature ideas go to [Discussions](https://github.com/ThePrismSystem/savehalla/discussions).
Report a security problem privately, as [SECURITY.md](SECURITY.md) describes.

## Pull requests

Changes reach `main` only through pull requests, which merge with a merge commit once every
check passes.

- Branch from `main` and name the branch `type/short-description`, such as `fix/pull-timeout`.
- Commit subjects and the pull request title follow
  [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/), such as
  `fix: keep the old save when a pull fails`. CI checks both, because the merge commit takes
  the title.
- Sign your commits. `main` refuses unsigned ones.
- Fill in the pull request template, including which tests cover the change.
- A change a player would notice gets a line in [CHANGELOG.md](CHANGELOG.md) under
  Unreleased. The README's [Development](README.md#development) section explains the format.

All but four of CI's checks come from scripts under `scripts/`, so you can run them
before pushing: `scripts/check-base.sh all`, `scripts/changelog.sh all`,
`scripts/check-shell.sh all` and `scripts/check-android.sh all`. The Development section
says what each one needs. CodeQL, fuzzing, the link check and the Gradle wrapper's check run
only in CI.

## Tests

New behavior and bug fixes come with tests. Write the test first and check that it fails
without the change. For a bug, the test reproduces it.

Put each test where the behavior can be seen:

- Logic gets a unit test, in `android/core` when it doesn't need Android and in `android/app`
  when it does.
- Code that talks to RomM also gets an integration test in `android/core/src/integrationTest`,
  which runs against RomM 5.5.2 in Docker.
- Code that needs root, the helper or a real emulator gets an instrumented test in
  `android/app/src/androidTest`.
- A change to a script under `scripts/` gets a bats test in `tests/`.

Readers of outside input, such as the helper's messages and emulator settings files, have
fuzz targets in `android/core/src/test/kotlin/io/github/theprismsystem/savehalla/core/fuzz`.
A new reader of that kind gets one too.

CI fails a pull request when fewer than 90% of the lines it changes are covered by tests, or
when a module's coverage drops under 80%.
