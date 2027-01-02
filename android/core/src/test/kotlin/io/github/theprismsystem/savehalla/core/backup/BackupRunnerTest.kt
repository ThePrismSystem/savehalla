package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.entry
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveUpload
import io.github.theprismsystem.savehalla.core.romm.StateUpload
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupRunnerTest {
    private val dir: File = Files.createTempDirectory("runner").toFile()
    private val tempDir = File(dir, "tmp")
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private var settings =
        Settings(
            deviceName = "Thor",
            serverUrl = "https://romm.example",
            deviceId = "dev-1",
            backupStarted = true,
            keepVersions = 5,
            watched = setOf("org.dolphinemu.dolphinemu"),
            profiles = mapOf("org.dolphinemu.dolphinemu" to "profile-1"),
        )
    private val events = mutableListOf<String>()

    private inner class FakeCollector : SaveCollector {
        val results = mutableMapOf<String, ArrayDeque<CollectResult>>()
        val requests = mutableListOf<CollectRequest>()
        var owners = emptyList<String>()
        var damaged: String? = null

        fun answer(
            target: GameTarget,
            vararg answers: CollectResult,
        ) {
            results[target.contentPath] = ArrayDeque(answers.toList())
        }

        override fun collect(
            request: CollectRequest,
            into: File,
        ): CollectResult {
            requests += request
            events += "collect ${request.contentPath}"
            val result = results.getValue(request.contentPath).removeFirst()
            if (result is CollectResult.Collected) into.writeText("unit of ${request.contentPath}")
            return result
        }

        override fun cardIds(
            layout: String,
            saveRoot: String,
            cardPath: String,
        ): List<String> = damaged?.let { throw UnreadableCard(it) } ?: owners

        override fun subdirs(layout: String) = listOf("GC")
    }

    private inner class FakeRomm : SaveUploader {
        val saves = mutableListOf<SaveUpload>()
        val bodies = mutableListOf<String>()
        val states = mutableListOf<StateUpload>()
        var failSave: (SaveUpload) -> RommException? = { null }
        var failState: (StateUpload) -> RommException? = { null }

        /** What the slot's newest save is, for when an upload's answer got lost. */
        var stored: SaveUpload? = null

        override suspend fun stored(upload: SaveUpload): RommSave? =
            stored?.takeIf { it.contentHash == upload.contentHash }?.let {
                RommSave(50, it.fileName, it.slot, "2026-12-22", it.contentHash, it.romId, it.emulator, it.deviceId)
            }

        override suspend fun uploadSave(upload: SaveUpload): RommSave {
            failSave(upload)?.let { throw it }
            saves += upload
            bodies += upload.body.readText()
            events += "save ${upload.romId}"
            return RommSave(
                saves.size,
                upload.fileName,
                upload.slot,
                "2026-12-22T00:00:00Z",
                upload.contentHash,
                upload.romId,
                upload.emulator,
                upload.deviceId,
            )
        }

        override suspend fun uploadState(upload: StateUpload): RommState {
            failState(upload)?.let { throw it }
            states += upload
            bodies += upload.body.readText()
            events += "state ${upload.fileName}"
            return RommState(
                states.size,
                upload.fileName,
                "2026-12-22T00:00:00Z",
                upload.romId,
                "romm-${upload.fileName}",
                upload.emulator,
                upload.deviceId,
            )
        }
    }

    private val collector = FakeCollector()
    private val romm = FakeRomm()
    private var copyFails = false
    private var helperGone = false
    private val runner =
        BackupRunner(
            collector,
            romm,
            records,
            { settings },
            BackupEnvironment(
                tempDir,
                { pkg -> "2512 of $pkg" },
                { NOW },
                { events += "uploading $it" },
            ) { path, into ->
                if (helperGone) throw HelperGone()
                if (copyFails) throw IOException("gone")
                into.writeText("state at $path")
            },
        )

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun collected(
        n: Int,
        change: SaveChange = SaveChange.CHANGED,
    ) = CollectResult.Collected("unit$n.gci", "content$n", change, byteArrayOf(n.toByte()))

    private fun plan(
        vararg targets: GameTarget,
        states: List<StateTarget> = emptyList(),
    ) = BackupPlan(targets.toList(), states, targets.associate { it.game.path to mapOf(gci(it) to entry(gci(it))) })

    private fun run(plan: BackupPlan) =
        runBlocking {
            runner.run(
                EmulatorRun(
                    "org.dolphinemu.dolphinemu",
                    dolphin,
                    "/root",
                    listOf("GC/x"),
                    mapOf(
                        "SlotA" to "8",
                    ),
                ),
                plan,
            )
        }

    private fun record(target: GameTarget) = records.read().game("org.dolphinemu.dolphinemu", target.game.path)

    @Test
    fun turningTheEmulatorOffStopsTheRun() {
        collector.answer(gshe, collected(1))
        romm.failSave = { null.also { settings = settings.copy(watched = emptySet()) } }
        val path = "StateSaves/GSHE01.s01"
        val state = StateTarget(gshe, 1, path, "sha", entry(path))
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe, gale, states = listOf(state))))
        assertEquals(1, romm.saves.size)
        assertEquals(emptyList(), romm.states)
        assertEquals(1, collector.requests.size)
    }

    @Test
    fun uploadsChangedUnitWithDeviceSlotAndKeep() {
        collector.answer(gshe, collected(1))
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe)))
        val upload = romm.saves.single()
        assertEquals(1, upload.romId)
        assertEquals("dolphin_standalone", upload.emulator)
        assertEquals("2512 of org.dolphinemu.dolphinemu", upload.emulatorVersion)
        assertEquals("Thor (dev-1) org.dolphinemu.dolphinemu", upload.slot)
        assertEquals("dev-1", upload.deviceId)
        assertEquals("content1", upload.contentHash)
        assertEquals(5, upload.keep)
        assertEquals("unit1.gci", upload.fileName)
        assertEquals(listOf("unit of /g/gshe.iso"), romm.bodies)
        val request = collector.requests.single()
        assertEquals(gshe.game.identity, request.game)
        assertEquals("dolphin_standalone", request.layout)
        assertEquals("/root", request.saveRoot)
        assertEquals(listOf("GC/x"), request.listing)
        assertEquals(mapOf("SlotA" to "8"), request.options)
        assertEquals("profile-1", request.profile)
        assertNull(request.state)
        val saved = assertNotNull(record(gshe))
        assertEquals(1, saved.romId)
        assertEquals("org.dolphinemu.dolphinemu", saved.pkg)
        assertEquals("2512 of org.dolphinemu.dolphinemu", saved.emulatorVersion)
        assertEquals("content1", saved.contentHash)
        assertEquals(NOW, saved.uploadedAtMs)
        assertEquals("Thor (dev-1) org.dolphinemu.dolphinemu", saved.slot)
        assertEquals(mapOf(gci(gshe) to entry(gci(gshe))), saved.snapshot)
        assertEquals(emptyList(), tempDir.listFiles().orEmpty().toList())
    }

    @Test
    fun twoWayUploadsToAutosave() {
        settings = settings.copy(mode = SyncMode.TWO_WAY)
        collector.answer(gshe, collected(1))
        run(plan(gshe))
        assertEquals("autosave", romm.saves.single().slot)
        assertEquals("autosave", record(gshe)?.slot)
    }

    @Test
    fun slotFallsBackToTheDeviceId() {
        settings = settings.copy(deviceName = null, keepVersions = null)
        collector.answer(gshe, collected(1))
        run(plan(gshe))
        assertEquals("dev-1 org.dolphinemu.dolphinemu", romm.saves.single().slot)
        assertNull(romm.saves.single().keep)
    }

    @Test
    fun unchangedUnitIsNotUploaded() {
        collector.answer(gshe, collected(1, SaveChange.UNCHANGED))
        assertEquals(BackupOutcome.Done(0, 1), run(plan(gshe)))
        assertEquals(emptyList(), romm.saves)
        val kept = assertNotNull(record(gshe))
        assertEquals(mapOf(gci(gshe) to entry(gci(gshe))), kept.snapshot)
        assertNull(kept.uploadedAtMs)
        assertEquals(emptyMap(), records.read().sigilState)
    }

    @Test
    fun anUploadRommStoredWithoutAnAnswerIsNotSentAgain() {
        collector.answer(gshe, collected(1), collected(1))
        // A proxy gave up while RomM stored the save.
        romm.failSave = { upload ->
            romm.stored = upload
            RommException.Http(504, "gateway timeout")
        }
        assertIs<BackupOutcome.Retry>(run(plan(gshe)))
        romm.failSave = { null }
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe)))
        assertEquals(emptyList(), romm.saves)
        assertEquals("content1", record(gshe)?.contentHash)
        assertEquals(emptyMap(), records.read().triedUploads)
    }

    @Test
    fun anUploadRommDidNotStoreIsSentAgain() {
        collector.answer(gshe, collected(1), collected(1))
        romm.failSave = { RommException.Http(504, "gateway timeout") }
        run(plan(gshe))
        romm.failSave = { null }
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe)))
        assertEquals(1, romm.saves.size)
        // The next save is another one, so nothing is asked about it.
        romm.stored = romm.saves.single()
        collector.answer(gshe, collected(2))
        run(plan(gshe))
        assertEquals(listOf("content1", "content2"), romm.saves.map { it.contentHash })
    }

    @Test
    fun saveFilesSigilFindsNoSaveInAreReported() {
        collector.answer(gshe, CollectResult.NoSaves())
        assertEquals(BackupOutcome.Done(0, 0), run(plan(gshe)))
        val name = gci(gshe).substringAfterLast('/')
        assertEquals("Found save files for this game but couldn't back them up: $name", record(gshe)?.problem)
        // Noted until the files change, so it isn't asked again every sync.
        assertEquals(setOf(gci(gshe)), record(gshe)?.snapshot?.keys)
    }

    private fun onSharedCard(target: GameTarget) = target.copy(game = target.game.copy(platform = "segacd"))

    @Test
    fun savesOfNoKnownGameOnASharedCardAreAskedAbout() {
        val (sonic, lunar) = onSharedCard(gshe) to onSharedCard(gale)
        val path = "saves/Genesis Plus GX/scd_U.brm"
        val plan = plan(sonic, lunar).let { it.copy(entries = it.entries.mapValues { mapOf(path to entry(path)) }) }
        val names = listOf("SONIC______", "LUNAR______")
        collector.answer(sonic, CollectResult.NoSaves(names), CollectResult.NoSaves())
        collector.answer(lunar, CollectResult.NoSaves(names), collected(1))
        run(plan)
        assertNull(record(sonic), "the card holds other games' saves, which is no error of this one")
        assertEquals(2, records.read().withoutSave.size)
        val asked = records.read().unclaimed
        assertEquals(names.map { CardSave("org.dolphinemu.dolphinemu", dolphin.layout, "segacd", it) }, asked)
        assertEquals("LUNAR", asked.last().shownName)
        records.update { it.withClaim(asked.last(), lunar.game.path) }
        collector.requests.clear()
        run(plan)
        // The game that got the save goes first, so that sigil takes it from the one before.
        assertEquals(listOf(listOf("LUNAR______"), emptyList()), collector.requests.map { it.claimed })
        assertEquals(emptyList(), records.read().unclaimed)
        assertEquals(1, romm.saves.size)
        assertEquals(
            listOf(sonic.game.path),
            records
                .read()
                .withoutSave.keys
                .map { it.path },
        )
    }

    /** Sigil restores to such a card only if it's as its last state tells. */
    @Test
    fun theStateOfACardThatGamesShareIsKeptWithoutAnUpload() {
        val (sonic, lunar) = onSharedCard(gshe) to onSharedCard(gale)
        val unchanged = CollectResult.Collected("unit", "content1", SaveChange.UNCHANGED, byteArrayOf(7))
        collector.answer(sonic, unchanged)
        run(plan(sonic))
        assertEquals(
            listOf("Bw=="),
            records
                .read()
                .sigilState.values
                .toList(),
        )
        collector.answer(lunar, CollectResult.NoSaves(state = byteArrayOf(8)), CollectResult.NoSaves())
        run(plan(lunar))
        assertEquals(
            listOf("CA=="),
            records
                .read()
                .sigilState.values
                .toList(),
        )
        run(plan(lunar))
        assertEquals(
            listOf("CA=="),
            records
                .read()
                .sigilState.values
                .toList(),
        )
        assertEquals(emptyList(), romm.saves)
    }

    @Test
    fun aComparisonWithRommAlsoFindsSavesOfNoKnownGame() {
        val lunar = onSharedCard(gale)
        val remote = RommSave(70, "s.zip", "autosave", "2026-12-31T00:00:00Z", "content1", 1, dolphin.layout, null)
        val run = EmulatorRun("org.dolphinemu.dolphinemu", dolphin, "/root", listOf("GC/x"), emptyMap())
        val found = CollectResult.Collected("unit", "content1", SaveChange.CHANGED, byteArrayOf(1), listOf("SONIC"))
        val path = "saves/Genesis Plus GX/scd_U.brm"
        val plan = plan(lunar).copy(entries = mapOf(lunar.game.path to mapOf(path to entry(path))))
        collector.answer(lunar, CollectResult.NoSaves(listOf("SONIC", "LUNAR"), byteArrayOf(8)), found)
        assertEquals(LocalSave.NO_SAVE, runBlocking { runner.compare(run, plan, lunar, remote) })
        val noted = records.read()
        // Sigil restores to the card only if it's as the last state tells.
        assertEquals(listOf("CA=="), noted.sigilState.values.toList())
        assertEquals(listOf("SONIC", "LUNAR"), noted.unclaimed.map { it.name })
        assertEquals(listOf(dolphin.layout), noted.withoutSave.values.toList())
        assertEquals(LocalSave.SAME, runBlocking { runner.compare(run, plan, lunar, remote) })
        assertEquals(listOf("SONIC"), records.read().unclaimed.map { it.name })
        assertEquals(emptyMap(), records.read().withoutSave)
    }

    @Test
    fun anAnswerDuringTheUploadIsActedOnByTheNextSync() {
        val lunar = onSharedCard(gale)
        val path = "saves/Genesis Plus GX/scd_U.brm"
        val plan = plan(lunar).copy(entries = mapOf(lunar.game.path to mapOf(path to entry(path))))
        val save = CardSave("org.dolphinemu.dolphinemu", dolphin.layout, "segacd", "LUNAR_2")
        collector.answer(lunar, collected(1), collected(2), collected(3, SaveChange.UNCHANGED))
        romm.failSave = { null.also { records.update { it.withClaim(save, lunar.game.path) } } }
        run(plan)
        assertEquals(emptySet(), record(lunar)?.snapshot?.keys)
        romm.failSave = { null }
        run(plan)
        assertEquals(setOf(path), record(lunar)?.snapshot?.keys)
        assertEquals(listOf(emptyList(), listOf("LUNAR_2")), collector.requests.map { it.claimed })
    }

    /** Its date is that of the last game to save on it, which can be another one. */
    @Test
    fun aSharedCardsDateSaysNothingOfTheGame() {
        val card = "GC/MemoryCardA.USA.raw"
        val planned = plan(gshe).copy(entries = mapOf(gshe.game.path to mapOf(card to entry(card))))
        collector.answer(gshe, collected(1), collected(2))
        collector.owners = listOf("GSHE", "GALE")
        run(planned)
        collector.owners = listOf("GSHE")
        run(planned)
        assertEquals(listOf(false, true), romm.saves.map { it.played != null })
    }

    @Test
    fun aCardThatCantBeReadStopsNoOtherGame() {
        val card = "memcards/GSHE_1.mcd"
        val planned = plan(gshe, gale)
        collector.answer(gshe, CollectResult.NoSaves())
        collector.answer(gale, collected(1))
        collector.damaged = "damaged"
        val outcome = run(planned.copy(entries = planned.entries + (gshe.game.path to mapOf(card to entry(card)))))
        assertEquals(BackupOutcome.Done(1, 0), outcome)
        assertEquals("SaveHalla can't read the memory card GSHE_1.mcd (damaged).", record(gshe)?.problem)
    }

    @Test
    fun anInstalledGamesOwnFilesAndBlankCardsAreNoSaves() {
        val files =
            listOf(
                "Wii/title/00010000/52534245/content/title.tmd",
                "memcards/GSHE_1.mcd",
            ).associateWith(::entry)
        collector.answer(gshe, CollectResult.NoSaves())
        val plan = plan(gshe).copy(entries = mapOf(gshe.game.path to files))
        assertEquals(BackupOutcome.Done(0, 0), run(plan))
        assertNull(record(gshe))
    }

    @Test
    fun sigilStateStoredOnlyAfterUpload() {
        collector.answer(gshe, collected(1), collected(2))
        romm.failSave = { RommException.Unreachable(IOException("down")) }
        run(plan(gshe))
        assertEquals(emptyMap(), records.read().sigilState)
        romm.failSave = { null }
        run(plan(gshe))
        assertEquals(
            mapOf(
                SigilStateKey("org.dolphinemu.dolphinemu", "gamecube", "dolphin_standalone") to
                    Base64.getEncoder().encodeToString(byteArrayOf(2)),
            ),
            records.read().sigilState,
        )
        collector.answer(gshe, collected(3))
        run(plan(gshe))
        assertContentEquals(byteArrayOf(2), collector.requests.last().state)
    }

    @Test
    fun failedUploadKeepsTheRecordAndAsksForRetry() {
        val before = GameRecord(1, mapOf(gci(gshe) to entry(gci(gshe), mtime = 0)), "old", 7, emptyMap(), null)
        records.write(SyncRecords(mapOf(GameKey("org.dolphinemu.dolphinemu", gshe.game.path) to before)))
        collector.answer(gshe, collected(1))
        collector.answer(gale, collected(2))
        romm.failSave = { RommException.Unreachable(IOException("down")) }
        val outcome = run(plan(gshe, gale))
        assertEquals(gshe.game.path, assertIs<BackupOutcome.Retry>(outcome).game)
        assertEquals(before, record(gshe))
        // The run stops at the failure: the next game isn't collected or sent.
        assertEquals(listOf("collect /g/gshe.iso"), events.filter { it.startsWith("collect") })
        assertEquals(listOf("uploading /g/gshe.iso"), events.filter { it.startsWith("uploading /") })
        assertEquals(emptyList(), tempDir.listFiles().orEmpty().toList())
    }

    @Test
    fun anUploadReplacesThePulledSavesId() {
        val pulled =
            GameRecord(1, mapOf(gci(gshe) to entry(gci(gshe), mtime = 0)), slot = "autosave", pulledSaveId = 70)
        records.write(SyncRecords(mapOf(GameKey("org.dolphinemu.dolphinemu", gshe.game.path) to pulled)))
        collector.answer(gshe, collected(1))
        run(plan(gshe))
        assertNull(record(gshe)?.pulledSaveId)
    }

    @Test
    fun serverErrorAsksForRetry() {
        collector.answer(gshe, collected(1))
        romm.failSave = { RommException.Http(503, null) }
        assertTrue(run(plan(gshe)) is BackupOutcome.Retry)
        assertNull(record(gshe))
    }

    @Test
    fun unauthorizedStopsTheRunAndMarksSignedOut() {
        collector.answer(gshe, collected(1))
        collector.answer(gale, collected(2))
        romm.failSave = { RommException.Unauthorized() }
        assertEquals(BackupOutcome.SignedOut, run(plan(gshe, gale)))
        assertEquals(listOf("collect /g/gshe.iso"), events.filterNot { it.startsWith("uploading") })
    }

    @Test
    fun signedOutAccountUploadsNothing() {
        settings = settings.copy(signedOut = true)
        assertEquals(BackupOutcome.SignedOut, run(plan(gshe)))
        assertEquals(emptyList(), collector.requests)
    }

    @Test
    fun uncollectedRetriesAfterOthers() {
        collector.answer(gshe, CollectResult.Refused(Refusal.Uncollected("MemoryCardA.USA.raw")), collected(1))
        collector.answer(gale, collected(2))
        assertEquals(BackupOutcome.Done(2, 0), run(plan(gshe, gale)))
        assertEquals(
            listOf("collect /g/gshe.iso", "collect /g/gale.iso", "save 2", "collect /g/gshe.iso", "save 1"),
            events.filterNot { it.startsWith("uploading") },
        )
    }

    @Test
    fun stillUncollectedKeepsLastError() {
        val refused = CollectResult.Refused(Refusal.Uncollected("MemoryCardA.USA.raw"))
        collector.answer(gshe, refused, refused)
        assertEquals(BackupOutcome.Done(0, 0), run(plan(gshe)))
        assertEquals("UNCOLLECTED: MemoryCardA.USA.raw", record(gshe)?.problem)
        assertEquals(emptyMap(), record(gshe)?.snapshot)
    }

    @Test
    fun ambiguousAsksForProfile() {
        collector.answer(gshe, CollectResult.Refused(Refusal.PickProfile(listOf("1", "2"))))
        assertEquals(BackupOutcome.NeedsProfile(listOf("1", "2")), run(plan(gshe)))
    }

    @Test
    fun otherRefusalRecordsAndContinues() {
        collector.answer(gshe, CollectResult.Refused(Refusal.Other("DAMAGED", null)))
        collector.answer(gale, collected(2))
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe, gale)))
        assertEquals("DAMAGED", record(gshe)?.problem)
        assertEquals("org.dolphinemu.dolphinemu", record(gshe)?.pkg)
    }

    @Test
    fun clientErrorRecordsAndContinues() {
        collector.answer(gshe, collected(1))
        collector.answer(gale, collected(2))
        romm.failSave = { if (it.romId == 1) RommException.Http(400, "bad file") else null }
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe, gale)))
        assertEquals("RomM answered 400: bad file", record(gshe)?.problem)
        assertEquals("content2", record(gale)?.contentHash)
        assertNull(record(gale)?.problem)
    }

    @Test
    fun backupOnlyUploadsOverSavesThisInstallNeverSaw() {
        // After a reinstall RomM may see a new device, whose own slot holds the last install's saves.
        collector.answer(gshe, collected(1))
        run(plan(gshe))
        assertEquals(true, romm.saves.single().overwrite)
    }

    @Test
    fun conflictAsksAndContinues() {
        // RomM answers 409 only in two-way, where uploads don't overwrite.
        settings = settings.copy(mode = SyncMode.TWO_WAY)
        collector.answer(gshe, collected(1))
        romm.failSave = { RommException.Conflict("newer") }
        assertEquals(BackupOutcome.Done(0, 0), run(plan(gshe)))
        val conflict =
            records
                .read()
                .conflicts.values
                .single()
        assertEquals(
            Triple(gshe.game.path, gshe.romId, "org.dolphinemu.dolphinemu"),
            Triple(conflict.path, conflict.romId, conflict.pkg),
        )
        assertEquals(NOW, conflict.localChangedAtMs)
    }

    @Test
    fun successClearsAnEarlierError() {
        records.write(
            SyncRecords(
                mapOf(
                    GameKey("org.dolphinemu.dolphinemu", gshe.game.path) to
                        GameRecord(1, errors = GameErrors("DAMAGED", "RomM answered 404", mapOf("a.s01" to "unread"))),
                ),
            ),
        )
        collector.answer(gshe, collected(1))
        run(plan(gshe))
        // What went wrong with a state is another matter.
        assertEquals(GameErrors(states = mapOf("a.s01" to "unread")), record(gshe)?.errors)
    }

    @Test
    fun anUnchangedSaveClearsItsError() {
        recorded { it.copy(errors = GameErrors(save = "DAMAGED")) }
        collector.answer(gshe, collected(1).copy(change = SaveChange.UNCHANGED))
        run(plan(gshe))
        assertNull(record(gshe)?.problem)
    }

    @Test
    fun aStatesErrorStaysUntilThatStateSyncs() {
        val states = listOf("StateSaves/GSHE01.s01", "StateSaves/GSHE01.s02")
        recorded { it.copy(errors = GameErrors(save = "DAMAGED", states = states.associateWith { "unread" })) }
        run(plan(states = listOf(StateTarget(gshe, 1, states[0], "sha", entry(states[0])))))
        assertEquals(GameErrors(save = "DAMAGED", states = mapOf(states[1] to "unread")), record(gshe)?.errors)
    }

    @Test
    fun aRefusedStateIsNotedOnThatState() {
        val path = "StateSaves/GSHE01.s01"
        romm.failState = { RommException.Http(400, null) }
        run(plan(states = listOf(StateTarget(gshe, 1, path, "sha", entry(path)))))
        assertEquals(GameErrors(states = mapOf(path to "RomM answered 400")), record(gshe)?.errors)
        romm.failState = { RommException.Conflict(null) }
        run(plan(states = listOf(StateTarget(gshe, 1, path, "sha", entry(path)))))
        assertEquals(setOf(path), record(gshe)?.errors?.states?.keys)
        assertNull(record(gshe)?.errors?.save)
    }

    @Test
    fun notStartedWithoutBackupStarted() {
        settings = settings.copy(backupStarted = false)
        assertEquals(BackupOutcome.Done(0, 0), run(plan(gshe)))
        settings = settings.copy(backupStarted = true, deviceId = null)
        assertEquals(BackupOutcome.Done(0, 0), run(plan(gshe)))
        assertEquals(emptyList(), collector.requests)
    }

    @Test
    fun gameWithoutAnIdentityIsSkipped() {
        val unknown = gshe.copy(game = gshe.game.copy(identity = null))
        assertEquals(BackupOutcome.Done(0, 0), run(BackupPlan(listOf(unknown), emptyList())))
        assertEquals(emptyList(), collector.requests)
    }

    @Test
    fun statesUploadAfterSaves() {
        val path = "StateSaves/GSHE01.s01"
        collector.answer(gshe, collected(1))
        val outcome = run(plan(gshe, states = listOf(StateTarget(gshe, 1, path, "sha", entry(path)))))
        assertEquals(BackupOutcome.Done(2, 0), outcome)
        assertEquals(
            listOf("save 1", "state GSHE01.s01"),
            events.filter {
                it.startsWith("save") ||
                    it.startsWith("state")
            },
        )
        val upload = romm.states.single()
        assertEquals(1, upload.romId)
        assertEquals("dolphin_standalone", upload.emulator)
        assertEquals("2512 of org.dolphinemu.dolphinemu", upload.emulatorVersion)
        assertEquals("dev-1", upload.deviceId)
        assertEquals("state at /root/$path", romm.bodies.last())
        val saved = assertNotNull(record(gshe))
        assertEquals(
            StateRecord(1, "sha", "romm-GSHE01.s01", "/root/StateSaves", 1_797_897_600_000),
            saved.states.values.single(),
        )
        assertEquals(entry(path), saved.snapshot[path])
        assertEquals(entry(gci(gshe)), saved.snapshot[gci(gshe)])
        assertEquals(emptyList(), tempDir.listFiles().orEmpty().toList())
    }

    @Test
    fun stateFailureAsksForRetry() {
        val path = "StateSaves/GSHE01.s01"
        romm.failState = { RommException.Unreachable(IOException("down")) }
        val outcome = run(plan(states = listOf(StateTarget(gshe, 1, path, "sha", entry(path)))))
        assertTrue(outcome is BackupOutcome.Retry)
        assertNull(record(gshe))
    }

    @Test
    fun helperGoneWhileCopyingAStateEndsTheRun() {
        val path = "StateSaves/GSHE01.s01"
        helperGone = true
        assertFailsWith<HelperGone> { run(plan(states = listOf(StateTarget(gshe, 1, path, "sha", entry(path))))) }
        assertNull(record(gshe)?.problem)
    }

    @Test
    fun unreadableStateIsRecordedAndSkipped() {
        val path = "StateSaves/GSHE01.s01"
        copyFails = true
        val outcome = run(plan(states = listOf(StateTarget(gshe, 1, path, "sha", entry(path)))))
        assertEquals(BackupOutcome.Done(0, 0), outcome)
        assertEquals("Couldn't read GSHE01.s01", record(gshe)?.problem)
        assertEquals(emptyList(), romm.states)
    }

    private fun recorded(change: (GameRecord) -> GameRecord) {
        val record = change(GameRecord(1, contentHash = "content1", slot = "Thor (dev-1) org.dolphinemu.dolphinemu"))
        records.write(SyncRecords(mapOf(GameKey("org.dolphinemu.dolphinemu", gshe.game.path) to record)))
    }

    @Test
    fun aSaveThePlayerPutBackGoesUpThoughSigilWantsTheRestoreAgain() {
        recorded { it.copy(putBackHere = true) }
        collector.answer(gshe, collected(2, SaveChange.RESTORE_UNDONE))
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe).copy(inRomm = setOf(gshe.game.path))))
        val saved = assertNotNull(record(gshe))
        assertFalse(saved.putBackHere)
        // Sigil still thinks of the save before this one, so the next pull mustn't take this one for a change.
        assertTrue(saved.sigilBehind)
        collector.answer(gshe, collected(3))
        run(plan(gshe))
        assertFalse(assertNotNull(record(gshe)).sigilBehind)
    }

    @Test
    fun aSavePutBackOverItselfIsNotSentAgain() {
        recorded { it.copy(putBackHere = true) }
        collector.answer(gshe, collected(1, SaveChange.UNCHANGED))
        assertEquals(BackupOutcome.Done(0, 1), run(plan(gshe)))
        assertFalse(assertNotNull(record(gshe)).putBackHere)
    }

    @Test
    fun aSaveOfTheOtherModePutBackOverItselfGoesUp() {
        recorded { it.copy(putBackHere = true, slot = Settings.SHARED_SLOT) }
        collector.answer(gshe, collected(1, SaveChange.UNCHANGED))
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe)))
        assertEquals("Thor (dev-1) org.dolphinemu.dolphinemu", assertNotNull(record(gshe)).slot)
    }

    @Test
    fun aPutBackSaveSigilKnowsAlreadyStillGoesUp() {
        recorded { it.copy(putBackHere = true) }
        collector.answer(gshe, collected(2, SaveChange.UNCHANGED))
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe)))
    }

    @Test
    fun aRestoreThatCameUndoneIsLeftForRommToSendAgain() {
        collector.answer(gshe, collected(2, SaveChange.RESTORE_UNDONE))
        val outcome = run(plan(gshe).copy(inRomm = setOf(gshe.game.path)))
        assertEquals(BackupOutcome.Done(0, 0, listOf(gshe.game.path)), outcome)
        assertEquals(emptyList(), romm.saves)
        // A backup can't bring it down, so what's here goes up.
        collector.answer(gshe, collected(2, SaveChange.RESTORE_UNDONE))
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe)))
    }

    @Test
    fun filesTheEmulatorsSettingsDontTellApartDontStopTheRun() {
        collector.answer(gshe, CollectResult.Refused(Refusal.AmbiguousFiles("a.raw\nb.raw")))
        collector.answer(gale, collected(2))
        assertEquals(BackupOutcome.Done(1, 0), run(plan(gshe, gale)))
        assertEquals("SaveHalla can't tell which of these the emulator uses: a.raw, b.raw", record(gshe)?.problem)
    }

    /** RetroArch without a playlist keeps disc 2's saves on a card of its own, under disc 1's ID. */
    @Test
    fun aCardThatOnlyHoldsOtherGamesSavesIsReported() {
        collector.owners = listOf("SCUS-94163")
        collector.answer(gshe, CollectResult.NoSaves())
        assertEquals(BackupOutcome.Done(0, 0), run(plan(gshe)))
        val noted = assertNotNull(record(gshe))
        assertEquals("The memory card found for this game only holds saves of other games: SCUS-94163", noted.problem)
        assertEquals(setOf(gci(gshe)), noted.snapshot.keys)
    }

    private companion object {
        const val NOW = 1_000L
    }
}
