package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The save of game [ROM] that [HERE] got from [SOURCE], and what becomes of it. */
class CopyOfTest {
    private val key = GameKey(HERE, PATH)
    private val copy = CopyOf(SOURCE, "one", "before", "one here")
    private val settings =
        Settings(
            serverUrl = "https://romm.example",
            deviceId = "dev-1",
            mode = SyncMode.BACKUP_ONLY,
            backupStarted = true,
            watched = setOf(HERE, SOURCE),
        ).let { it.copy(sameSaves = it.sameSaves.with(PATH, true)) }

    /** A copy of the save [hash] that this emulator never synced before. */
    private fun ofThisOne(hash: String) = CopyOf(HERE, hash, null, "third", isBaseKnown = true)

    private fun records(
        here: CopyOf?,
        source: GameRecord?,
    ) = SyncRecords(
        games =
            listOfNotNull(
                key to GameRecord(ROM, pkg = HERE, uploadedAtMs = 3, copyOf = here),
                source?.let { GameKey(SOURCE, PATH) to it.copy(pkg = SOURCE) },
            ).toMap(),
    )

    private fun settled(
        source: GameRecord?,
        here: CopyOf = copy,
    ) = records(here, source).withCopiesSettled(HERE, settings) { NOW }.games.getValue(key)

    @Test
    fun onlyAnUnchangedCopyWaits() {
        val record = GameRecord(ROM, copyOf = copy)
        assertTrue(record.waitsForSource(changed = false))
        assertFalse(record.waitsForSource(changed = true))
        assertFalse(record.copy(copyOf = copy.copy(isOverdue = true)).waitsForSource(changed = false))
        assertFalse(GameRecord(ROM).waitsForSource(changed = false))
        assertFalse(null.waitsForSource(changed = false))
    }

    @Test
    fun aCopyNamesWhereItsSaveCameFrom() {
        val ofHere = { hash: String, all: SyncRecords -> all.sourceOf(HERE, PATH, hash, "third") }
        val passedOn = copy.copy(here = "third")
        assertEquals(passedOn, ofHere("one here", records(copy.copy(sinceMs = 1, isOverdue = true), null)))
        // The player saved there since, so the save is that emulator's own.
        assertEquals(ofThisOne("two"), ofHere("two", records(copy, null)))
        assertEquals(
            ofThisOne("one here"),
            ofHere("one here", records(null, null)),
        )
        assertEquals(ofThisOne("one here"), ofHere("one here", SyncRecords()))
    }

    /** RomM has no hash for some saves, and then only their IDs tell them apart. */
    @Test
    fun aSourceWhoseSavesHaveNoHashIsSeenToSyncAnother() {
        val source = GameRecord(ROM, pulledSaveId = 5, slot = "slot")
        val waiting = records(null, source).sourceOf(SOURCE, PATH, "one", "one here")
        assertEquals(5, waiting.beforeId)
        assertEquals(waiting.copy(sinceMs = NOW), settled(source, waiting).copyOf)
        assertNull(settled(source.copy(pulledSaveId = 6), waiting).copyOf)
        // One that never synced before did so now.
        val first = records(null, null).sourceOf(SOURCE, PATH, "one", "one here")
        assertNull(settled(source, first).copyOf)
    }

    /**
     * It can mean that the source never synced, or that RomM had no hash for its save. Taken for sent, the copy would
     * be replaced by RomM's older save.
     */
    @Test
    fun aCopyThatBeta1NotedWithoutAHashIsNotTakenForSent() {
        val stored = """{"pkg":"$SOURCE","hash":"one","before":null,"here":"one here"}"""
        val waiting = Json.decodeFromString(CopyOf.serializer(), stored)
        val source = GameRecord(ROM, pulledSaveId = 5, slot = "slot")
        assertEquals(waiting.copy(sinceMs = NOW), settled(source, waiting).copyOf)
        assertNull(settled(source.copy(contentHash = "one", pulledSaveId = null), waiting).copyOf)
    }

    @Test
    fun aCopyThatAnEarlierVersionNotedStillReads() {
        val stored = """{"pkg":"$SOURCE","hash":"one","before":"before","here":"one here"}"""
        assertEquals(copy, Json.decodeFromString(CopyOf.serializer(), stored))
    }

    @Test
    fun aCopyWaitsWhileItsSourceHasSentNothing() {
        val waits = copy.copy(sinceMs = NOW)
        val old = GameRecord(ROM, contentHash = "before", slot = "slot")
        val sent = old.copy(contentHash = "one")
        listOf(null, old, sent.copy(slot = null), sent.copy(romId = 2)).forEach {
            assertEquals(waits, settled(it).copyOf)
        }
    }

    @Test
    fun aCopyIsSyncedOnceItsSourceIs() {
        val sent = GameRecord(ROM, contentHash = "one", slot = "slot", uploadedAtMs = 7)
        val record = settled(sent)
        assertEquals(listOf("one", "slot", 7L), listOf(record.contentHash, record.slot, record.uploadedAtMs))
        assertNull(record.copyOf)
        assertEquals(3, settled(sent.copy(uploadedAtMs = null)).uploadedAtMs)
        assertNull(settled(sent.copy(contentHash = "newer")).slot)
        assertNull(settled(sent, copy.copy(isOverdue = true)).copyOf)
    }

    @Test
    fun onlyThoseThatWaitForTheSameSaveWaitForItsSender() {
        val third = GameKey("org.third", PATH)
        val all = { waits: CopyOf? ->
            records(copy, null).let { it.copy(games = it.games + (third to GameRecord(ROM, copyOf = waits))) }
        }
        val after = { waits: CopyOf?, hash: String ->
            all(waits)
                .withSender(key, hash)
                .games
                .getValue(third)
                .copyOf
        }
        val same = copy.copy(here = "third")
        assertEquals(ofThisOne("one here"), after(same, "one here"))
        assertEquals(same, after(same, "something else"))
        val others = listOf(null, same.copy(pkg = "org.other"), same.copy(hash = "two"))
        others.forEach { assertEquals(it, after(it, "one here")) }
        assertEquals(SyncRecords(), SyncRecords().withSender(key, "one here"))
    }

    @Test
    fun aCopyIsKeptInTheStoredRecord() {
        listOf(copy, copy.copy(before = null, sinceMs = 5, isOverdue = true)).forEach {
            assertEquals(it, Json.decodeFromString<CopyOf>(Json.encodeToString(it)))
        }
    }

    private companion object {
        const val ROM = 1
        const val PATH = "/games/a.iso"
        const val HERE = "org.here"
        const val SOURCE = "org.source"
        const val NOW = 1_000_000L
    }
}
