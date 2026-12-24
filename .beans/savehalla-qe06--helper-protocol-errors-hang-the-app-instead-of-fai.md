---
# savehalla-qe06
title: Helper protocol errors hang the app instead of failing
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T17:26:48Z
parent: savehalla-i33f
---

Hello has no timeout, so a protocol change hangs before the version check; an undecodable request is answered with id 0; a request that fails to encode leaves its caller waiting.

PR 2: Security and the root helper. Found by: Core code review, Silent failure review, Type design review (types 3, silent-failures M2, code-core S10).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review 3: The helper protocol's version handshake doesn't survive a change to its own shape, and an undecodable request hangs its caller

- **Where:**
  - `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/helper/HelperMessages.kt:259-265`: strict `HelperJson`, no `ignoreUnknownKeys`.
  - `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/helper/HelperServer.kt:213-219`: a decode failure is answered with `Failure(0, BAD_REQUEST)`.
  - `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/helper/HelperSession.kt:94-100`: `pending.remove(0)` matches nothing.
  - `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/start/HelperLauncher.kt:120-128`: `hello()` has no timeout. `HelperProbe` has one.
- **Risk:** `WRONG_PROTOCOL` only works while every helper version can decode every app's `Hello`. Today `Hello`/`HelloOk` are unchanged since v1, so this is latent. Once any field is added to `Hello`, an old helper still running after an app update rejects it as BAD_REQUEST with id 0. The app's `hello()` then awaits forever, and `ensureRunning` never reaches `retire()`/`start()`; `SyncEmulatorWorker` stalls until WorkManager kills it. The reverse case (newer helper, older app; a field added to `HelloOk`) closes the session, so `Stop` can't be sent and the old app can never retire the helper.
- **Change:**
  - Freeze `Hello`/`HelloOk`/`Failure` as the version envelope: decode them with `ignoreUnknownKeys = true`, or decode `{op, id, protocol}` first.
  - On a decode failure, read `id` from the raw `JsonObject` and answer with that id.
  - Wrap `hello()` in `withTimeout`, as `HelperProbe` does.

### Silent failure review M2: Silent failure review

`app/helper/HelperServer.kt:217` with `core/helper/HelperSession.kt:99`: a request the helper can't decode is answered with `Failure(id=0)`, which matches no pending call. `call()` has no timeout, so the caller waits until WorkManager's 10-minute limit.

### Core code review S10: Core code review

`core/helper/HelperSession.kt:62-66`: if `build(id)` or encoding throws, the `pending` entry is left behind. Build and encode before registering.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

HelperJson decodes with ignoreUnknownKeys, so Hello, HelloOk and Failure from a newer app or helper still read. The helper answers an undecodable request with its own id (HelperJson.idOf) instead of 0. HelperSession.call takes timeoutMs (30 s; walks 120 s) and throws HelperTimeout, and builds and encodes the request before noting it as waiting. Tests: HelperSessionTest.callTimesOut, HelperReplyTest.helloFromANewerHelperStillDecodes, helloFromANewerAppStillDecodes, requestTheHelperCantReadIsAnsweredWithItsId.
