package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ProcSnapshotTest {
    private val proc: File = Files.createTempDirectory("proc").toFile()

    private fun process(
        name: String,
        cmdline: String?,
    ) {
        val dir = File(proc, name).also { it.mkdirs() }
        if (cmdline != null) File(dir, "cmdline").writeText(cmdline)
    }

    @AfterTest
    fun cleanUp() {
        proc.deleteRecursively()
    }

    @Test
    fun readsWatchedCmdlines() {
        process("100", "org.dolphinemu.dolphinemu\u0000")
        process("101", "org.dolphinemu.dolphinemu:sandbox\u0000--flag\u0000")
        process("200", "com.other\u0000")
        process("300", null)
        process("400", "")
        process("self", "org.dolphinemu.dolphinemu\u0000")
        val running = ProcSnapshot.read(ProcSnapshot.names(proc), setOf("org.dolphinemu.dolphinemu"))
        assertEquals(mapOf(100 to "org.dolphinemu.dolphinemu", 101 to "org.dolphinemu.dolphinemu"), running)
    }

    @Test
    fun missingProcIsEmpty() {
        assertEquals(emptyMap(), ProcSnapshot.names(File(proc, "none")))
    }

    @Test
    fun diffReportsStartAndDeath() {
        val events = ProcSnapshot.diff(mapOf(1 to "a", 5 to "b"), mapOf(2 to "a", 5 to "b"), 9)
        assertEquals(listOf(HelperEvent(EventType.DIED, "a", 1, 9), HelperEvent(EventType.STARTED, "a", 2, 9)), events)
    }

    @Test
    fun mainsAreProcessesNamedJustLikeThePackage() {
        process("100", "org.dolphinemu.dolphinemu:sandbox\u0000")
        process("101", "org.dolphinemu.dolphinemu\u0000--flag\u0000")
        process("102", "com.other\u0000")
        process("self", "org.dolphinemu.dolphinemu\u0000")
        assertEquals(
            mapOf("org.dolphinemu.dolphinemu" to 101),
            ProcSnapshot.mains(ProcSnapshot.names(proc), setOf("org.dolphinemu.dolphinemu")),
        )
    }
}
