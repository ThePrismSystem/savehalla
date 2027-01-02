package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.definitions.UnreadSaves
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A two-way run that can't see all saves, or what RomM has, replaces nothing there and keeps the questions. */
class PartlyReadSyncTest : EmulatorSyncFixture() {
    private val state = "StateSaves/GSHE01.s01"
    private val stateKey = ConflictKey(GameKey(pkg, disc.path), state)
    private val saveKey = ConflictKey(GameKey(pkg, disc.path))
    private val question get() = records.read().conflicts[stateKey]

    private fun bothWays() = settings.update { it.copy(mode = SyncMode.TWO_WAY) }

    private fun theirState(name: String = "GSHE01.s01") =
        RommState(7, name, "2026-12-23T11:00:00", 7, fakeStateHash(7), "dolphin_standalone", "dev-2")

    private fun save(
        id: Int,
        hash: String,
        at: String,
    ) = RommSave(id, "save.gci", "autosave", at, hash, 7, "dolphin_standalone", null)

    /** Both devices changed the state since the last sync, and a run that saw everything asked about it. */
    private fun askedAboutAState() {
        bothWays()
        write(gci)
        write(state, "my state")
        sync(twoWay = twoWay())
        remoteSaves = listOf(save(1, "content", "now"))
        write(state, "my newer state")
        remoteStates = listOf(theirState())
        sync(twoWay = twoWay())
        assertNotNull(question)
        assertEquals(1, states.size)
    }

    @Test
    fun aCutListingLeavesAStateQuestionAlone() {
        askedAboutAState()
        truncateWalks = true
        val result = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertEquals(1, states.size)
        assertNotNull(question)
        assertTrue("your save states wait" in result.fallback.orEmpty(), result.fallback)
    }

    @Test
    fun aCutSettingsFolderLeavesAStateQuestionAlone() {
        askedAboutAState()
        cutFolders += "${root.path}/StateSaves"
        sync(twoWay = twoWay())
        assertEquals(1, states.size)
        assertNotNull(question)
    }

    @Test
    fun aRommThatWontListItsSavesLeavesTheQuestionsAlone() {
        askedAboutAState()
        listFailure = RommException.Http(422, "rom_ids")
        val slotB = dolphin.copy(unread = listOf(UnreadSaves("GC/.*", "{name}'s slot B isn't backed up.")))
        val result = assertIs<SyncResult.Ran>(sync(listOf(slotB), twoWay = twoWay()))
        assertEquals(1, states.size)
        assertNotNull(question)
        // A standing note doesn't hide that two-way sync is paused.
        assertTrue("Dolphin's slot B" in result.fallback.orEmpty(), result.fallback)
        assertTrue("Two-way sync is paused" in result.fallback.orEmpty(), result.fallback)
    }

    @Test
    fun aCutListingOnANewDeviceReplacesNoState() {
        bothWays()
        write(gci)
        write(state, "an old state")
        remoteStates = listOf(theirState())
        truncateWalks = true
        sync(twoWay = twoWay())
        assertEquals(emptyList(), states.map { it.fileName })
        assertEquals(1, saves.size)
        // Once everything is read, it is a question as ever.
        truncateWalks = false
        remoteSaves = listOf(save(1, "content", "now"))
        sync(twoWay = twoWay())
        assertNotNull(question)
    }

    @Test
    fun inBackUpOnlyACutListingStillSendsTheStates() {
        write(gci)
        write(state, "my state")
        truncateWalks = true
        sync(twoWay = twoWay())
        assertEquals(listOf("GSHE01.s01"), states.map { it.fileName })
    }

    /** RomM would refuse the save, and the question would start over without RomM's side and the answer. */
    @Test
    fun aCutListingKeepsTheAnswerAboutASave() {
        bothWays()
        write(gci)
        remoteSaves = listOf(save(9, "theirs", "2026-12-23T11:00:00"))
        sync(twoWay = twoWay())
        val asked = assertNotNull(records.read().conflicts[saveKey])
        assertTrue(asked.rommSideKnown)
        records.update { assertNotNull(Conflicts.answer(it, asked, Choice.KEEP_DEVICE)) }
        truncateWalks = true
        uploadFailure = RommException.Conflict("newer save")
        sync(twoWay = twoWay())
        assertNull(records.read().conflicts[saveKey])
        assertEquals(setOf(saveKey), records.read().answers.keys)
        assertEquals(emptyList(), saves)
        truncateWalks = false
        uploadFailure = null
        sync(twoWay = twoWay())
        assertEquals(listOf(true), saves.map { it.overwrite })
        assertNull(records.read().conflicts[saveKey])
    }

    @Test
    fun aCutListingKeepsTheQuestionAboutASave() {
        bothWays()
        write(gci)
        remoteSaves = listOf(save(9, "theirs", "2026-12-23T11:00:00"))
        sync(twoWay = twoWay())
        val asked = assertNotNull(records.read().conflicts[saveKey])
        truncateWalks = true
        uploadFailure = RommException.Conflict("newer save")
        sync(twoWay = twoWay())
        assertEquals(asked, records.read().conflicts[saveKey])
    }

    @Test
    fun aDamagedCardOnANewDeviceReplacesNoState() {
        val station = File(dir, "duckstation").apply { mkdirs() }
        val name = "com.github.stenzek.duckstation"
        val chd = File(games, "Crash.chd").apply { writeText("crash") }
        identities[chd.name] = GameIdentity("psx", "SCUS-94900", "SCUS-94900", "SCUS-94900", 0)
        roms = mutableListOf(rom(7, "SCUS-94900", platform = "psx"))
        write("memcards/Crash_1.mcd", under = station)
        cards["memcards/Crash_1.mcd"] = listOf("SCUS-94900")
        write("memcards/Other_1.mcd", under = station)
        damagedCards += "memcards/Other_1.mcd"
        write("savestates/SCUS-94900_1.sav", "an old state", station)
        val duckstation =
            EmulatorDefinition(
                "duckstation",
                "DuckStation",
                listOf(name),
                "duckstation",
                listOf("psx"),
                mapOf("psx" to listOf("chd")),
                listOf(station.path),
                states = listOf(StateRule("savestates", "^(?<id>.+)_(?<slot>\\d+)\\.sav$", IdForm.TITLE_ID)),
            )
        settings.update { it.copy(mode = SyncMode.TWO_WAY, watched = setOf(name)) }
        remoteStates = listOf(theirState("SCUS-94900_1.sav").copy(emulator = "duckstation"))
        sync(listOf(duckstation), forPackage = name, twoWay = twoWay())
        assertEquals(emptyList(), states.map { it.fileName })
        assertEquals(1, saves.size)
    }
}
