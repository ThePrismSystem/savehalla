package io.github.theprismsystem.savehalla.core.files

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RootPathsTest {
    @Test
    fun privateFolderNeedsRoot() {
        assertTrue(RootPaths.needsRoot("/data/data/com.joeyos.dolphinemu/shared_prefs"))
    }

    @Test
    fun androidDataNeedsRootOnEveryVolume() {
        assertTrue(RootPaths.needsRoot("/storage/emulated/0/Android/data/org.dolphinemu.dolphinemu/files"))
        assertTrue(RootPaths.needsRoot("/storage/1234-ABCD/Android/data/org.ppsspp.ppsspp/files"))
        assertTrue(RootPaths.needsRoot("/storage/emulated/0/Android/data"))
    }

    @Test
    fun sharedStorageIsReadDirectly() {
        assertFalse(RootPaths.needsRoot("/storage/1234-ABCD/Emulation/dolphin-emu"))
        assertFalse(RootPaths.needsRoot("/storage/emulated/0/PSP Games"))
    }

    @Test
    fun aPathIsJudgedByWhereItLeads() {
        assertTrue(RootPaths.needsRoot("/storage/emulated/0/../../../data/data/io.app/files"))
        assertTrue(RootPaths.needsRoot("//data//data/io.app"))
        assertTrue(RootPaths.needsRoot("/proc/self/root/storage/emulated/0/Saves"))
        assertFalse(RootPaths.needsRoot("/data/../storage/emulated/0/Saves"))
        assertFalse(RootPaths.needsRoot("/storage/emulated/0/Android/data.bak/x"))
    }

    @Test
    fun dotsAfterALinkLeadWhereTheLinkDoes() {
        // As /system/vendor, a link to /vendor. In the text alone, its `..` would be /system.
        val dir = Files.createTempDirectory("paths").toFile().canonicalFile
        val private = File(dir, "one/Android/data/io.app").apply { mkdirs() }
        val link = File(dir, "system/vendor").apply { parentFile.mkdirs() }
        Files.createSymbolicLink(link.toPath(), File(dir, "one/deep").apply { mkdirs() }.toPath())
        assertTrue(private.isDirectory)
        assertTrue(RootPaths.needsRoot("$link/../Android/data/io.app"))
        assertFalse(RootPaths.needsRoot("$dir/system/../one/deep"))
        assertTrue(RootPaths.needsRoot("/storage/../\u0000"))
        dir.deleteRecursively()
    }
}
