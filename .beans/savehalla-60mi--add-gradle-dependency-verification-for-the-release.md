---
# savehalla-60mi
title: Add Gradle dependency verification for the release build
status: todo
type: task
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T14:29:03Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: App code review (code-app S12).

## Checklist

- [ ] Do it, with tests where it changes behavior

## Review findings

### App code review S12: Supply chain

No `gradle/verification-metadata.xml` exists. The release APK (`release.yml`, build job) bundles artifacts from Google, Maven Central and JitPack (libsu, built on demand) with no hash checks. Fix: enable Gradle dependency verification. Otherwise `release.yml` is sound:
  - the key never shares a job with Gradle
  - passwords are passed through `env:`, the keystore is written with `umask 077` and removed by a `trap`
  - the certificate SHA-256 is pinned
  - every action is pinned to a SHA
  - the tag must be on `main`

---

Overall code quality: **7/10**. The code is careful and well documented, and the CI and release setup is strong. But the root helper's boundaries (forged log events, unchecked package names, thread crashes that freeze held emulators) and the hold/pull coordination (the hold list wiped by `sees`, pulls outlasting holds, no exception handling on the launch path) have real defects.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.
