---
# savehalla-60mi
title: Add Gradle dependency verification for the release build
status: completed
type: task
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T18:05:57Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: App code review (code-app S12).

## Checklist

- [x] Do it, with tests where it changes behavior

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

## Summary of Changes

android/gradle/verification-metadata.xml holds sha256 checksums for every dependency CI resolves (500 components), so Gradle refuses a download that doesn't match. scripts/update-verification.sh regenerates it by running each check-android.sh Gradle step, plus the device APKs, with --write-verification-metadata sha256 and the build cache off; the README says when to run it. lint, test, build, the device APKs and integration all passed with verification on. Hosted Renovate may fail to refresh the file; a dependency PR then needs the script run and the file committed.
