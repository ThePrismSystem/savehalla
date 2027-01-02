package io.github.theprismsystem.savehalla.core.store

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.settings.NotificationMode
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.sync.Answer
import io.github.theprismsystem.savehalla.core.sync.Choice
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JsonFileStoreTest {
    @Serializable
    data class Counter(
        val count: Int = 0,
    )

    private val dir: File = Files.createTempDirectory("store").toFile()
    private val file = File(dir, "counter.json")
    private val store = JsonFileStore(file, Counter.serializer()) { Counter() }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun defaultWhenMissing() {
        assertEquals(Counter(), store.read())
        assertFalse(file.exists())
    }

    @Test
    fun readAppliesTheUpgrade() {
        file.writeText("""{"count": 3}""")
        val upgraded = JsonFileStore(file, Counter.serializer(), { it.copy(count = it.count * 10) }) { Counter() }
        assertEquals(Counter(30), upgraded.read())
        assertEquals(Counter(31), upgraded.update { it.copy(count = it.count + 1) })
    }

    @Test
    fun anUpdateThatChangesNothingWritesNothing() {
        var told = 0
        val telling = JsonFileStore(file, Counter.serializer(), onWrite = { told++ }) { Counter() }
        assertEquals(Counter(), telling.update { it.copy(count = 0) })
        assertFalse(file.exists())
        telling.update { it.copy(count = 1) }
        val before = Files.readAttributes(file.toPath(), "fileKey,lastModifiedTime")
        telling.update { it.copy(count = 1) }
        assertEquals(before, Files.readAttributes(file.toPath(), "fileKey,lastModifiedTime"))
        assertEquals(1, told)
    }

    @Test
    fun roundTrips() {
        store.write(Counter(7))
        assertEquals(Counter(7), JsonFileStore(file, Counter.serializer()) { Counter() }.read())
        assertEquals(setOf("counter.json", "counter.json.bak"), dir.list()?.toSet())
    }

    @Test
    fun damagedFileFallsBackToTheBackup() {
        store.write(Counter(1))
        store.write(Counter(2))
        // Damaged after it was written: by the card it's on, or an app that wrote it wrongly.
        file.writeText("{not json")
        assertEquals(Counter(2), store.read())
        assertEquals("{not json", File(dir, "counter.json.corrupt").readText())
        assertEquals(Counter(2), JsonFileStore(file, Counter.serializer()) { Counter() }.read())
    }

    @Test
    fun resetIsReported() {
        val reported = mutableListOf<File>()
        val reporting = JsonFileStore(file, Counter.serializer(), onReset = { reported += it }) { Counter() }
        file.writeText("{not json")
        assertEquals(Counter(), reporting.read())
        assertEquals(listOf(file), reported)
        // The next start finds the default, and no second reset.
        JsonFileStore(file, Counter.serializer(), onReset = { reported += it }) { Counter(9) }
            .let { assertEquals(Counter(), it.read()) }
        assertEquals(listOf(file), reported)
        // A missing file is a first start, not a reset.
        file.delete()
        reporting.read()
        assertEquals(listOf(file), reported)
    }

    @Test
    fun unknownAnswerIsDroppedAndTheRestLoads() {
        // A choice a newer version added, and a bare one from alpha.2, which can't say what it was about.
        val records = File(dir, "records.json")
        records.writeText(
            """
            {"answers":{
              "a:/g/one.iso":{"choice":"KEEP_ROMM","remoteId":70},
              "a:/g/two.iso":{"choice":"KEEP_BOTH","remoteId":71},
              "a:/g/three.iso":{"remoteId":72},
              "a:/g/four.iso":"KEEP_DEVICE"
            },"ownSync":["a"]}
            """.trimIndent(),
        )
        val read = JsonFileStore(records, SyncRecords.serializer()) { SyncRecords() }.read()
        assertEquals(mapOf(ConflictKey.parse("a:/g/one.iso") to Answer(Choice.KEEP_ROMM, remoteId = 70)), read.answers)
        assertEquals(setOf("a"), read.ownSync)
    }

    @Test
    fun unknownEnumValueLoads() {
        // Written by a newer version, then read by this one: only the value it doesn't know goes back to its default.
        val settings = File(dir, "settings.json")
        settings.writeText(
            """{"serverUrl":"https://romm.example","mode":"EVERY_WAY","watched":["org.dolphinemu.dolphinemu"]}""",
        )
        val read = JsonFileStore(settings, Settings.serializer()) { Settings() }.read()
        assertEquals("https://romm.example", read.serverUrl)
        assertEquals(SyncMode.BACKUP_ONLY, read.mode)
        assertEquals(setOf("org.dolphinemu.dolphinemu"), read.watched)
    }

    @Test
    fun updateIsAtomic() {
        List(100) { thread { store.update { it.copy(count = it.count + 1) } } }.forEach { it.join() }
        assertEquals(100, store.read().count)
    }

    @Test
    fun updateReturnsTheNewValue() {
        assertEquals(Counter(1), store.update { it.copy(count = it.count + 1) })
    }

    @Test
    fun corruptFileWithoutABackupFallsBackToDefaultAndKeepsCopy() {
        file.writeText("{not json")
        assertEquals(Counter(), store.read())
        assertEquals("{not json", File(dir, "counter.json.corrupt").readText())
        assertTrue(file.exists())
    }

    @Test
    fun unknownKeysAreIgnored() {
        file.writeText("""{"count":3,"later":"field"}""")
        assertEquals(Counter(3), store.read())
    }

    @Test
    fun settingsDefaults() {
        val settings = JsonFileStore(File(dir, "settings.json"), Settings.serializer()) { Settings() }.read()
        assertEquals(NotificationMode.ALWAYS, settings.notification)
        assertEquals(10, settings.keepVersions)
        assertTrue(settings.startAtBoot)
        assertFalse(settings.signedOut)
    }

    @Test
    fun aMissingFileComesBackFromItsBackup() {
        store.write(Counter(4))
        file.delete()
        assertEquals(Counter(4), store.read())
        assertTrue(file.exists())
    }

    @Test
    fun aMissingFileWithADamagedBackupIsAReset() {
        val reported = mutableListOf<File>()
        File(dir, "counter.json.bak").writeText("{not json")
        val reporting = JsonFileStore(file, Counter.serializer(), onReset = { reported += it }) { Counter() }
        assertEquals(Counter(), reporting.read())
        assertEquals(listOf(file), reported)
    }

    @Test
    fun aFileIsParsedOnlyWhenItChanged() {
        val target = File(dir, "cached.json")
        var parsed = 0
        val store = JsonFileStore(target, Settings.serializer(), { it.also { parsed++ } }) { Settings() }
        target.writeText("""{"deviceName":"Thor"}""")
        repeat(3) { assertEquals("Thor", store.read().deviceName) }
        assertEquals(1, parsed)
        target.writeText("""{"deviceName":"Odin 2"}""")
        assertEquals("Odin 2", store.read().deviceName)
        store.write(Settings(deviceName = "Pocket"))
        assertEquals("Pocket", store.read().deviceName)
        assertEquals(2, parsed)
    }
}
