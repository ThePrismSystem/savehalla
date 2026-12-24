package io.github.theprismsystem.savehalla.core.store

import io.github.theprismsystem.savehalla.core.settings.NotificationMode
import io.github.theprismsystem.savehalla.core.settings.Settings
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
    fun roundTrips() {
        store.write(Counter(7))
        assertEquals(Counter(7), JsonFileStore(file, Counter.serializer()) { Counter() }.read())
        assertEquals(listOf("counter.json"), dir.list()?.toList())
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
    fun corruptFileFallsBackToDefaultAndKeepsCopy() {
        file.writeText("{not json")
        assertEquals(Counter(), store.read())
        assertEquals("{not json", File(dir, "counter.json.corrupt").readText())
        assertFalse(file.exists())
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
}
