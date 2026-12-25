---
# savehalla-zdy3
title: Smaller hardening from the practice table
status: completed
type: task
priority: low
tags:
    - pr-5
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:54:53Z
parent: savehalla-7zrk
---

Full paths in the start command, the boot script's owner and mode, one unavailable type for the helper, and an exhaustive package check.

PR 5: Root helper security. Found by: Root helper security review, Type design review (helper:practices, types:T11, types:T12).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Root helper security review practices: Practices not fully met

| Prefer Binder or another Android IPC that can authenticate | Partly: a socket, but authenticated | HelperServer.kt | https://developer.android.com/privacy-and-security/security-tips |
| No untrusted search path (CVE-2013-6768) | Partly: helper uses full paths; the start command finds `pm`, `setsid`, `app_process` by PATH | StartCommand.kt:26, 51 | https://cveawg.mitre.org/api/cve/CVE-2013-6768 |
| Root code comes only from places others cannot write | Not met for the start file (H1); met for su, the Thor service and the boot line | ScriptStarter.kt:26 | https://developer.android.com/training/data-storage/manage-all-files |
| Exit when the app is removed or updated | Not met (L1); an update is handled by the app's version check | HelperServer.kt:118 | https://github.com/topjohnwu/libsu/blob/master/service/src/main/java/com/topjohnwu/superuser/internal/RootServiceServer.java |
| Exit when idle | Not met by design: it watches for closes | HelperServer.kt:118 | same |
| Least privilege: capabilities, SELinux domain | Not met: UID 0 with whatever the starter gave | HelperMain.kt | https://kernelsu.org/guide/app-profile.html |
| Scope access to the operation | Partly (M1) | SyncGraph.kt:164 | https://developer.android.com/topic/security/risks/path-traversal |
| Close check-to-open races, verify the descriptor | Partly: O_NOFOLLOW walk is good; L4 remains | ProcFolders.kt:94-106 | https://developer.android.com/privacy-and-security/risks/content-resolver |
| Signal by pidfd, not PID | Not met: owner check then kill; small reuse window | HelperServer.kt:147-152 | https://man7.org/linux/man-pages/man2/pidfd_send_signal.2.html |
| Check the boot script's owner and mode before relying on it | Not met: copied as they are | BootScript.kt:23-49 | (general practice) |

### Type design review T11: HelperTimeout and HelperGone are unrelated IOExceptions

`C/helper/HelperSession.kt:23-33`. Callers that treat HelperGone specially miss a timeout: `C/backup/BackupPlanner.kt:79-83` notes a helper timeout as an unreadable state file; `C/sync/PullRunner.kt:202-206,287-291` blames the game; `A/launch/LaunchPrompt.kt:51-65` lets it escape `ack()` and `resume()`, and `ack()` runs outside the try that resumes the emulator (the helper's own limit still releases it). Give both a sealed parent `HelperUnavailable` and catch that.

### Type design review T12: The helper's package check uses `else -> null`

`C/helper/HelperRequestHandler.kt:197-202`. A new ControlRequest that names a package would skip the root helper's `knows()` check without a compiler warning. Ack and Resume already skip it, harmlessly, since they only match existing holds. List every subtype, or give ControlRequest an abstract `packages`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The start command sets its PATH first and the boot line uses full paths. The boot script must belong to root or system, and the new one is writable by its owner alone. HelperGone and HelperTimeout share HelperUnavailable, which callers now catch. The package check lists every request. Left as they are: capabilities and the SELinux domain, which the starters set, and signalling by PID, as Android's Os has no pidfd call.
