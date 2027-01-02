package io.github.theprismsystem.savehalla.core.watch

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProcessOwnerTest {
    private val proc: File = Files.createTempDirectory("proc").toFile()
    private val owner = ProcessOwner(proc) { mapOf(EMU to EMU_UID)[it] }

    private fun process(
        pid: Int,
        name: String,
        uid: Int,
        state: String = "S (sleeping)",
    ) {
        val dir = File(proc, pid.toString()).apply { mkdirs() }
        File(dir, "cmdline").writeText("$name\u0000--flag\u0000")
        File(
            dir,
            "status",
        ).writeText("Name:\t${name.take(15)}\nUmask:\t0077\nState:\t$state\nUid:\t$uid\t$uid\t$uid\t$uid\nGid:\t$uid\n")
    }

    @AfterTest
    fun cleanUp() {
        proc.deleteRecursively()
    }

    @Test
    fun pidOfAnotherAppIsNotOwned() {
        process(100, "com.attacker", 10200)
        process(101, EMU, EMU_UID)
        assertFalse(owner.owns(100, EMU))
        assertTrue(owner.owns(101, EMU))
        assertFalse(owner.owns(102, EMU))
    }

    @Test
    fun anotherAppNamedLikeTheEmulatorIsNotOwned() {
        process(100, EMU, 10200)
        assertFalse(owner.owns(100, EMU))
    }

    @Test
    fun emulatorSubprocessesAreOwnedButAnotherUsersCloneIsNot() {
        process(100, "$EMU:sandbox", EMU_UID)
        // A cloned app or one in a work profile. Its saves are in that user's folders.
        process(101, EMU, 10 * PER_USER + EMU_UID)
        assertTrue(owner.owns(100, EMU))
        assertFalse(owner.owns(101, EMU))
    }

    @Test
    fun processBoundButNotYetNamedIsOwnedByItsUid() {
        // At am_proc_bound, Android hasn't given the process its package name yet.
        process(100, "<pre-initialized>", EMU_UID)
        process(101, "<pre-initialized>", 10200)
        assertTrue(owner.owns(100, EMU))
        assertFalse(owner.owns(101, EMU))
    }

    @Test
    fun unknownPackageOwnsNothing() {
        process(100, "org.other", 10300)
        assertFalse(owner.owns(100, "org.other"))
    }

    @Test
    fun onlyTheSystemUidsSystemServerCounts() {
        process(518, "system_server", 1000)
        process(600, "system_server", 10200)
        assertTrue(owner.isSystemServer(518))
        assertFalse(owner.isSystemServer(600))
        assertFalse(owner.isSystemServer(601))
        // Found once, then known: the pid answers even after its /proc entry is gone.
        File(proc, "518").deleteRecursively()
        assertTrue(owner.isSystemServer(518))
    }

    @Test
    fun processWithoutAReadableUidIsNotOwned() {
        val dir = File(proc, "100").apply { mkdirs() }
        File(dir, "cmdline").writeText("$EMU\u0000")
        File(dir, "status").writeText("Name:\t$EMU\n")
        assertFalse(owner.owns(100, EMU))
        File(dir, "status").writeText("Name:\t$EMU\nUid:\tnone\n")
        assertFalse(owner.owns(100, EMU))
    }

    @Test
    fun onlyAKnownUidOfAnotherAppRulesAProcessOut() {
        process(100, EMU, 10200)
        process(101, EMU, 10 * PER_USER + EMU_UID)
        assertFalse(owner.hasUidOf(100, EMU))
        assertFalse(owner.hasUidOf(101, EMU))
        // Gone, or a package whose UID can't be read.
        assertTrue(owner.hasUidOf(102, EMU))
        assertTrue(owner.hasUidOf(100, "org.other"))
        assertFalse(owner.isUidOf(10200, EMU))
    }

    @Test
    fun stoppedProcessesOfTheEmulatorsAreFound() {
        process(100, EMU, EMU_UID, "T (stopped)")
        process(101, EMU, EMU_UID, "S (sleeping)")
        process(102, "<pre-initialized>", EMU_UID, "T (stopped)")
        process(103, EMU, 10200, "T (stopped)")
        // A debugger holds this one.
        process(104, EMU, EMU_UID, "t (tracing stop)")
        assertEquals(listOf(100, 102), (100..105).filter { owner.isStopped(it, listOf("org.other", EMU)) })
        assertFalse(owner.isStopped(100, listOf("org.other")))
    }

    @Test
    fun aProcessStartTimeIsReadPastItsName() {
        val dir = File(proc, "100").apply { mkdirs() }
        File(dir, "stat").writeText("100 (my) emu (x) S 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 4242 20 21")
        assertEquals("4242", owner.startOf(100))
        File(dir, "stat").writeText("100 (emu) S 1 2")
        assertNull(owner.startOf(100))
        assertNull(owner.startOf(101))
    }

    private companion object {
        const val EMU = "org.emu"
        const val EMU_UID = 10150
        const val PER_USER = 100_000
    }
}
