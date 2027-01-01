package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.PosixFileAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame

class FileAccessForTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = Files.createTempDirectory("pick").toFile()
    private val helper = FakeHelper(root, emptySet(), scope)

    @AfterTest
    fun cleanUp() {
        helper.close()
        scope.cancel()
        root.deleteRecursively()
    }

    private fun pick(path: String) = FileAccessFor.pick(path, helper.session)

    @Test
    fun androidDataUsesRoot() {
        assertIs<RootFileAccess>(pick("/storage/emulated/0/Android/data/org.dolphinemu.dolphinemu/files"))
        assertIs<RootFileAccess>(pick("/storage/1234-ABCD/Android/data/org.ppsspp.ppsspp"))
        assertIs<RootFileAccess>(pick("/storage/emulated/0/Android/data"))
    }

    @Test
    fun dataDataUsesRoot() {
        assertIs<RootFileAccess>(pick("/data/data/org.azahar_emu.azahar/files"))
        assertIs<RootFileAccess>(pick("/data/user/0/org.azahar_emu.azahar"))
    }

    @Test
    fun sharedStorageUsesPosix() {
        assertSame(PosixFileAccess, pick("/storage/emulated/0/PSP"))
        assertSame(PosixFileAccess, pick("/storage/emulated/0/Android/database"))
        assertSame(PosixFileAccess, pick("/storage/emulated/0/database/x"))
    }

    @Test
    fun filesPackedHereAreReachedTheSameWay() {
        assertSame(PlainFileAccess, FileAccessFor.timed("/storage/emulated/0/Documents/pico8/data/a", helper.session))
        assertIs<RootFileAccess>(FileAccessFor.timed("/data/data/org.scummvm.scummvm/files/a", helper.session))
    }
}
