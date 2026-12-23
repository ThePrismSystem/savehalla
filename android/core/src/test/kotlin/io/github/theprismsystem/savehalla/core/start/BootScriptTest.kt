package io.github.theprismsystem.savehalla.core.start

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BootScriptTest {
    private val dir: File = Files.createTempDirectory("boot").toFile()
    private val file = File(dir, "boot_start.sh")
    private val line = StartCommand.build("io.github.theprismsystem.savehalla", StartFile.STARTER, 7)
    private val boot = BootScript(file)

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
}
