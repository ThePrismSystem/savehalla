---
# savehalla-elen
title: Screen tests check a callback; the view models that store answers have no tests
status: completed
type: task
priority: high
tags:
    - pr-6
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T23:28:54Z
parent: savehalla-0wo0
---

PR 6: Tests. Found by: Test quality review (test-quality P1-6).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review P1-6: Test names promise storing and queuing, but the tests only check a lambda, and the ViewModels that do the storing have no test.

- Tests: `ConflictScreenDeviceTest.kt:95` (`keepRommsStoresTheChoiceAndQueuesASync`), `ScreensDeviceTest.kt:134` (`pickingACandidateStoresTheAnswer`) and `ScreensDeviceTest.kt:141` (`notInRommStoresNull`). Each renders the composable with a callback and asserts only that the callback ran.
- The real work happens in `ConflictViewModel.answer` (`Conflicts.answer` followed by `SyncEmulatorWorker.enqueue` for the conflict's package) and `WhichGameViewModel.answer` (`answers.with`, `pending.without` and enqueue). No test at any level covers them, and Kover leaves the `ui` package out (`app/build.gradle.kts:116`).
- What slips through: an answer stored under the wrong key (state conflicts use `path#slot`), a package looked up after the record changed, or a missing enqueue. The conflict or question would then never resolve, and every test would pass.
- Fix: rename the three tests to `...CallsBackWith...`. Add instrumented ViewModel tests that assert `records.read().answers`, `answers.read()` and a queued `WorkInfo` tagged `sync:<pkg>`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

Done: device tests for ConflictViewModel, WhichGameViewModel and UploadGamesViewModel check the stored answer or setting and the queued or cancelled work; the three callback tests are named ...CallsBackWith...
