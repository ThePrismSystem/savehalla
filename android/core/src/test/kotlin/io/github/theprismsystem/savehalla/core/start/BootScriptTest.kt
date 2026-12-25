package io.github.theprismsystem.savehalla.core.start

import io.github.theprismsystem.savehalla.core.helper.FileOwnership
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BootScriptTest {
    private val dir: File = Files.createTempDirectory("boot").toFile()
    private val file = File(dir, "boot_start.sh")
    private val line =
        StartCommand.bootLine(
            "/data/app/~~A==/io.github.theprismsystem.savehalla-B==/base.apk",
            StartFile.STARTER,
        )
    private val ownership = Ownership()
    private var trusted = true
    private val boot = BootScript(file, ownership) { trusted }

    /** Records which file each replacement copies its owner, mode and label from; can fail like a full disk. */
    private class Ownership : FileOwnership {
        val copied = mutableListOf<Pair<String, String>>()
        var fail = false

        override fun likeFile(
            model: File,
            target: File,
        ) {
            if (fail) throw IOException("No space left on device")
            copied += model.name to target.name
        }

        override fun likeFolder(
            folder: File,
            target: File,
        ) = error("not used")
    }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun bootLineIsAddedOnce() {
        file.writeText("#!/system/bin/sh\n")
        assertTrue(boot.set(line, enabled = true))
        assertTrue(boot.set(line, enabled = true))
        assertEquals("#!/system/bin/sh\n$line\n", file.readText())
    }

    @Test
    fun bootLineIsRemoved() {
        file.writeText("#!/system/bin/sh\n$line\n")
        assertTrue(boot.set(line, enabled = false))
        assertEquals("#!/system/bin/sh\n", file.readText())
    }

    @Test
    fun otherBootLinesStay() {
        val others = "#!/system/bin/sh\necho 1 > /sys/kernel/fan\nsh /data/local/tmp/ram.sh &"
        file.writeText(others)
        boot.set(line, enabled = true)
        assertEquals("$others\n$line\n", file.readText())
        boot.set(line, enabled = false)
        assertEquals("$others\n", file.readText())
    }

    @Test
    fun anOlderVersionsLineIsReplaced() {
        val older = StartCommand.build("io.github.theprismsystem.savehalla", StartFile.STARTER, 6)
        file.writeText("$older\n")
        boot.set(line, enabled = true)
        assertEquals("$line\n", file.readText())
    }

    @Test
    fun noBootScriptIsNotFound() {
        assertFalse(boot.set(line, enabled = true))
        assertFalse(file.exists())
    }

    @Test
    fun theNewScriptReplacesTheOldWholeWithItsOwnerAndLabel() {
        file.writeText("#!/system/bin/sh\n")
        boot.set(line, enabled = true)
        val (model, target) = ownership.copied.single()
        assertEquals("boot_start.sh", model)
        assertTrue(target != model)
        assertEquals(listOf("boot_start.sh"), dir.list().orEmpty().toList())
    }

    @Test
    fun aWriteThatFailsLeavesTheScriptAsItWas() {
        file.writeText("#!/system/bin/sh\necho fan\n")
        ownership.fail = true
        assertFailsWith<IOException> { boot.set(line, enabled = true) }
        assertEquals("#!/system/bin/sh\necho fan\n", file.readText())
        assertEquals(listOf("boot_start.sh"), dir.list().orEmpty().toList())
    }

    @Test
    fun anUnchangedScriptIsNotWritten() {
        file.writeText("#!/system/bin/sh\n$line\n")
        boot.set(line, enabled = true)
        assertEquals(emptyList(), ownership.copied)
    }

    @Test
    fun refreshPointsAnExistingLineAtTheCurrentApp() {
        val before =
            StartCommand.bootLine(
                "/data/app/~~Old==/io.github.theprismsystem.savehalla-1==/base.apk",
                StartFile.STARTER,
            )
        file.writeText("echo fan\n$before\n")
        assertTrue(boot.refresh(line))
        assertEquals("echo fan\n$line\n", file.readText())
    }

    @Test
    fun refreshAddsNoLineWhenStartAtBootIsOff() {
        file.writeText("echo fan\n")
        assertFalse(boot.refresh(line))
        assertEquals("echo fan\n", file.readText())
        assertEquals(emptyList(), ownership.copied)
    }

    @Test
    fun refreshWithoutABootScriptDoesNothing() = assertFalse(boot.refresh(line))

    @Test
    fun anAppsScriptIsLeftAlone() {
        file.writeText("echo hello\n")
        trusted = false
        assertFailsWith<IOException> { boot.set(line, enabled = true) }
        assertEquals("echo hello\n", file.readText())
    }

    @Test
    fun onlyItsOwnerCanWriteTheNewScript() {
        file.writeText("echo hello\n")
        assertTrue(boot.set(line, enabled = true))
        val others = setOf(PosixFilePermission.GROUP_WRITE, PosixFilePermission.OTHERS_WRITE)
        assertEquals(emptySet(), Files.getPosixFilePermissions(file.toPath()) intersect others)
    }
}
