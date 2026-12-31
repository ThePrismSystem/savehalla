---
# savehalla-iiq5
title: Magisk refuses root without a prompt on the Thor
status: completed
type: task
priority: low
created_at: 2026-12-30T18:47:44Z
updated_at: 2026-12-31T19:36:52Z
parent: savehalla-13q6
---

On a Thor with Magisk 31.1, su from SaveHalla gave 'request rejected' and Magisk showed no prompt. Magisk had no rule for the app and no setting for an automatic answer. The cause is not known. SaveHalla shows a clear message, and the root service of the Thor works, so players with a stock Thor are not affected.

## Tasks

- [x] Find the cause
- [x] Add advice to the message if the cause is a Magisk setting

## Summary of Changes

Magisk 31.1 removed the root prompt (its changelog: "superuser access is now explicitly granted ahead of time in the Superuser tab"). Its su refuses each app that has no rule. SaveHalla's message and docs/how-it-works.md now tell the player to turn on SaveHalla in Magisk first.
