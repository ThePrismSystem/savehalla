---
# savehalla-vuvn
title: A sync still running can send the new server's token to the old server
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Stop running syncs when the server changes and bind each client to one token.

PR 1: Answers, restores and writes under a running game. Found by: App code review (app:S8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S8: A running sync can send a new server's token to the old server

`P/work/SyncGraph.kt:117-121`, `P/account/AccountRepository.kt:24-43`. A client holds the old URL but reads the token at each request, and changing servers doesn't cancel running syncs. The old run can send the new token to the old address, then write old RomM IDs into records that `forgetServer` just cleared. Plausible; needs a server change without signing out first, which the upload sign-in screen allows. Fix: cancel work tagged `sync` in `onNewServer` and wait for it, and bind each client to one token.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Changing servers cancels running work, waits for it, then forgets the old server and stores the new sign-in. Each client gets a token only while its server is the signed-in one.
