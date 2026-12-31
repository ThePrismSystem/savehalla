---
# savehalla-iiq5
title: Magisk refuses root without a prompt on the Thor
status: todo
type: task
priority: low
created_at: 2026-12-30T18:47:44Z
updated_at: 2026-12-31T19:00:41Z
parent: savehalla-13q6
---

On a Thor with Magisk 31.1, su from SaveHalla gave 'request rejected' and Magisk showed no prompt. Magisk had no rule for the app and no setting for an automatic answer. The cause is not known. SaveHalla shows a clear message, and the root service of the Thor works, so players with a stock Thor are not affected.

## Tasks

- [ ] Find the cause with a test app that asks for root
- [ ] Add advice to the message if the cause is a Magisk setting
