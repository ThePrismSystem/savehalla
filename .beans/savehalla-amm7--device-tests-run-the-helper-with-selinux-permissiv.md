---
# savehalla-amm7
title: Device tests run the helper with SELinux permissive
status: completed
type: task
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T17:58:35Z
parent: savehalla-i33f
---

Denials that would happen on a real device never show up in CI.

PR 2: Security and the root helper. Found by: App code review (code-app S11).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### App code review S11: `scripts/device-test.sh:42`

`setenforce 0` runs the helper's device tests permissive. SELinux denials that would happen on enforcing devices (an `untrusted_app` connecting to the helper's socket, `setxattr` of labels, `app_process` from the APK) go unnoticed. Fix: keep enforcing for at least the refusal probe and one write test, or document the gap.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

device-test.sh now sets SELinux to enforcing instead of permissive for the whole run. On the emulator every device test (109 plus the 2-test starter pass) and the shell refusal probe passed enforcing, with no denials logged, so nothing needed a permissive part. The script says why, and that the helper runs in adb root's su domain there rather than a root manager's.
