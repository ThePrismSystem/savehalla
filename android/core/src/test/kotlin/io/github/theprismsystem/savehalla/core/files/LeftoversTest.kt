package io.github.theprismsystem.savehalla.core.files

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LeftoversTest {
    private val cache = Files.createTempDirectory("cache").toFile()
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    @AfterTest
    fun cleanUp() {
        cache.deleteRecursively()
    }

    private fun file(
        path: String,
        age: Long,
    ) = File(cache, path).apply {
        parentFile.mkdirs()
        writeText("x")
        setLastModified(now - age)
    }

    @Test
    fun onlyOldFilesOfKilledWorkGo() {
        file("drive123.zip", 2 * day)
        file("pull/app/unit.now", 2 * day)
        file("drive456.zip", day / 2)
        file("backup/app/unit-x1box-1", day / 2)
        file("other/kept", 2 * day)
        Leftovers.clear(cache, now)
        val left = cache.walk().filter { it.isFile }.map { it.relativeTo(cache).path }
        assertEquals(setOf("drive456.zip", "backup/app/unit-x1box-1", "other/kept"), left.toSet())
    }
}
