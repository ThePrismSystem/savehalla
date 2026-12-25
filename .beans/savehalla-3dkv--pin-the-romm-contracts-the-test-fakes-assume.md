---
# savehalla-3dkv
title: Pin the RomM contracts the test fakes assume
status: completed
type: task
priority: high
tags:
    - pr-6
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T23:19:16Z
parent: savehalla-0wo0
---

The listed save's hash equals the uploaded one, granted scopes equal the requested ones, RomM's ROM hashes equal SaveHalla's, the device name lookup works, and the save filter works with several ROM IDs. The scopes field defaults to empty and should fail loudly instead.

PR 6: Tests. Found by: Core code review, Test quality review (test-quality P1-1, test-quality P1-2, test-quality P1-3, test-quality T1, code-core INT).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review P1-1: Every fake echoes the save `content_hash` the client sent, and nothing checks that real RomM does the same.

- Fakes: `android/core/src/test/.../sync/EmulatorSyncFixture.kt:196`, `.../sync/TwoWaySyncTest.kt:108`, `.../backup/BackupRunnerTest.kt:99`. They return `RommSave(contentHash = upload.contentHash)`. `LaunchCheckTest.kt:90` (`nothingNewerResumes`) and `TwoWaySyncTest.kt:297` (`remote("synced")`) depend on that echo.
- Production depends on it too. `BackupRunner.kt:284` records the client's hash after an upload, and `TwoWayPlanner.kt:85-86` compares that record with RomM's `content_hash` to decide whether RomM is newer.
- Integration: `android/core/src/integrationTest/.../RommIntegrationTest.kt:156-173` (`savedOnOneDeviceDownloadsOnAnother`) checks `romId`, `emulator` and `originDeviceId` of the listed save but never `contentHash`. The e2e two-way test (`EndToEndDeviceTest.kt:212`) never launches a third time with nothing changed.
- What slips through: RomM 5.5.2 recomputing, normalising or dropping the client's save hash (it already hashes states itself). Two-way would then see "newer in RomM" after every upload. The result would be a launch popup on every start, needless pulls and safety copies, and false conflicts. Every unit test and the e2e test would stay green.
- Fix: in the integration test, `assertEquals(sha256("from the first"), listed.contentHash)`. In the e2e test, after the final upload of the two-way test, launch the stand-in again and assert that no popup takes focus within the answer window and that no new safety copy appears.

### Test quality review P1-2: The scopes RomM grants are never checked against the real server, and the DTO hides a mismatch.

- `RommDtos.kt:54`: `DeviceTokenDto.scopes` defaults to `emptyList()`, with unknown keys ignored. `AccountRepository.kt:28` turns `uploadGames` off when the grant lacks `roms.write`.
- `RommClientTest.kt:106-120` uses hand-written JSON (`"scopes":[...]`). `RommIntegrationTest.kt:286-288` (`signIn`) throws `poll.scopes` away, even for the `uploadGames = true` sign-in at line 239.
- What slips through: RomM returning scopes under another key or shape, such as a space-separated string. Every sign-in would then quietly turn game uploads off, and no test would notice.
- Fix: in `signIn`, `assertEquals(scopes.toSet(), poll.scopes)`.

### Test quality review P1-3: Hash matching is never tested against a hash real RomM produced.

- `RommIntegrationTest.kt:100` only asserts `disc.hashes.isNotEmpty()`. `MatcherTest` and `CatalogSyncTest` build `CatalogRom.hashes` in the same format `FileHasher` produces, so they assume the formats agree. The e2e test matches the disc by title ID, so the hash path never runs end to end.
- What slips through: a format gap such as CRC case or padding, or RomM hashing different bytes than `FileHasher`. Matching by hash would never succeed, and games without a readable ID would stay "not in RomM".
- Fix: in `platformsAndRomsListTheTestGames`, compute `FileHasher.hash(File("../../test/romm/library/roms/ngc/SaveHalla Disc (USA).iso"))` and assert that `disc.hashes` contains its md5 and sha1, and the crc in the form the Matcher uses. Do the same for the GBA cartridge.

### Test quality review T1: Test quality review

**Integ, RommIntegrationTest. Pin the three contracts the fakes assume.** Cheap, and catches P1-1 to P1-3.
   - The listed save's `contentHash` equals the hash uploaded.
   - `Granted.scopes` equals the requested scopes.
   - `disc.hashes` contains `FileHasher` md5, sha1 and crc of the repo test files.
   - `sync.deviceName(first.id)` returns the device's name.

### Core code review INT: Integration test gaps

The tests use real I/O against an ephemeral RomM 5.5.2 (`scripts/romm-test-server.sh` tears it down), with unique per-run names. Gaps: `content_hash` round-tripping on saves is never asserted, although two-way sync depends on RomM returning the hash it was given. `RommSaveSync.saves/states` with more than one `rom_ids` value is never exercised, so whether RomM honours the multi-ID filter is untested.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

Done: the integration test pins the listed save hash, the granted scopes, RomM's ROM hashes against FileHasher, and a save list across two games; a token answer without scopes now fails. RomM lists its own hash of a save (the MD5 of a file, or of a zip's entry lines), which sigil's content hash is made to equal, so the test now sends that hash as a device does. The device name lookup can't work on RomM 5.5.2 and is split out as savehalla-4ndq.
