package io.github.theprismsystem.savehalla.core.files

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
}
