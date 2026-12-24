---
# savehalla-bj8l
title: The helper pauses processes named in event log lines it doesn't verify
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T16:14:49Z
parent: savehalla-i33f
---

If other apps can write those lines, an app could freeze any process or fake a close so a pull writes under a running emulator. Check on the emulator who can write them before choosing the fix.

PR 2: Security and the root helper. Found by: App code review (code-app I2).

## Checklist

- [ ] Check on the emulator whether an ordinary app can write these event log lines
- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I2: Spoofable event-log lines drive root `SIGSTOP`s and close detection

- **Where:** `P/helper/HelperServer.kt:124-133` (`Signals.stop(hold.pid)` at 130), fed by `android/core/.../core/watch/EventLogParser.kt:71-82`. `bound()`/`process()` take the pid and process name from the line body and ignore the writer pid (`linePid`).
- **What goes wrong:** `android.util.EventLog.writeEvent(int tag, Object...)` is public API. Any installed app can write tag 30010 with `[0, <any pid>, com.retroarch]`, and `logcat -b events -v brief` prints it as `am_proc_bound`. If that package is on the hold list, the helper `SIGSTOP`s an arbitrary pid as root. That pid could be `system_server` or SurfaceFlinger. The app then acknowledges the hold, so it can last up to 60 s, and the attacker can repeat it. A forged `am_proc_died`/`am_kill` for a running emulator marks it closed. In two-way mode the worker's `sees()` then answers "not running", and RomM's save is written under the running emulator. (The platform behaviour of `EventLog` comes from knowledge of Android; the code path was read end to end.)
- **Fix:** Before stopping, check that the pid really belongs to the package. `/proc/<pid>/status` `Uid:` should equal the package's UID from `packages.list`, and `/proc/<pid>/cmdline` should equal the package name. In the parser, accept `am_*`/`wm_create_activity` lines only when `linePid` is `system_server`'s pid. For `DIED`, confirm `/proc/<pid>` is gone.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Probe on the emulator (2026-12-24)

An instrumentation test running as an ordinary app UID (10194) called EventLog.writeEvent with tags 30010, 30014 and 30011, naming pid 424242 and the fake emulator's package. logcat -b events -v brief printed am_proc_bound, am_proc_start and am_proc_died lines for it, with the writer's own pid (10111) in the parentheses; system_server's lines carry its pid (518). So apps can forge these lines, and the writer pid tells them apart.

## Summary of Changes

EventLogParser takes a ProcessCheck and drops am_proc_start, am_proc_died, am_kill, am_proc_bound and wm_create_activity lines not written by system_server (ProcessOwner checks /proc/<pid>/cmdline is system_server with UID 1000, and remembers its pid). An activity line from a pid the parser hasn't learned of counts only if ProcessOwner says that pid runs as the package (UID from packages.list, modulo the per-user range, and a process name of the package or package:name). HelperServer checks the same before SIGSTOP and drops a hold whose pid isn't the emulator's. Tests: ProcessOwnerTest (five cases on a fake /proc), EventLogParserTest.processLinesNotFromSystemServerAreIgnored (the lines the probe wrote) and pauseWrittenByAnotherAppIsIgnored. Deaths from system_server are trusted as they are: am_kill precedes a SIGKILL.
