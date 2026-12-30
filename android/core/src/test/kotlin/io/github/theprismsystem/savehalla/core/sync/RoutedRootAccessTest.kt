package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class RoutedRootAccessTest {
    private class Recorder(
        private val name: String,
    ) : SaveRootAccess {
        val calls = mutableListOf<String>()

        override suspend fun exists(path: String): Boolean {
            calls += "exists $path"
            return true
        }

        override suspend fun readText(path: String): String {
            calls += "readText $path"
            return name
        }

        override suspend fun walk(
            root: String,
            maxDepth: Int,
        ): Walked {
            calls += "walk $root"
            return Walked(emptyList())
        }

        override suspend fun copy(
            path: String,
            into: File,
        ) {
            calls += "copy $path"
        }

        override suspend fun sha256(path: String): String {
            calls += "sha256 $path"
            return name
        }

        override suspend fun write(
            path: String,
            from: File,
        ) {
            calls += "write $path"
        }

        override suspend fun remove(path: String) {
            calls += "remove $path"
        }
    }

    private val helper = Recorder("helper")
    private val local = Recorder("local")
    private val routed = RoutedRootAccess(helper, local)

    @Test
    fun privateFoldersGoThroughTheHelper() =
        runTest {
            val path = "/storage/emulated/0/Android/data/org.dolphinemu.dolphinemu/files"
            routed.exists(path)
            routed.walk(path, 2)
            routed.copy("$path/GC/x.gci", File("unused"))
            assertEquals("helper", routed.readText("/data/data/org.dolphinemu.dolphinemu/shared_prefs/p.xml"))
            assertEquals("helper", routed.sha256("$path/StateSaves/GZLE01.s01"))
            routed.write("$path/StateSaves/GZLE01.s01", File("unused"))
            routed.remove("$path/StateSaves/GZLE01.s01")
            assertEquals(7, helper.calls.size)
            assertEquals(emptyList(), local.calls)
        }

    @Test
    fun sharedStorageIsReadDirectly() =
        runTest {
            val path = "/storage/1234-ABCD/Emulation/dolphin-emu"
            routed.exists(path)
            routed.walk(path, 2)
            routed.copy("$path/GC/x.gci", File("unused"))
            assertEquals("local", routed.readText("$path/Config/Dolphin.ini"))
            assertEquals("local", routed.sha256("$path/StateSaves/GZLE01.s01"))
            routed.write("$path/StateSaves/GZLE01.s01", File("unused"))
            routed.remove("$path/StateSaves/GZLE01.s01")
            assertEquals(7, local.calls.size)
            assertEquals(emptyList(), helper.calls)
        }

    @Test
    fun onlyTheHelperKnowsWhatAnotherAppMayOpen() {
        val grants = FolderGrants(setOf("content://a"), allFiles = true)
        val root =
            object : SaveRootAccess by helper {
                override suspend fun grants(pkg: String) = grants
            }
        assertEquals(grants, runBlocking { RoutedRootAccess(root, LocalRootAccess()).grants("org.pkg") })
        assertEquals(null, runBlocking { LocalRootAccess().grants("org.pkg") })
    }

    @Test
    fun theAppKnowsTheSdCards() {
        val card = LocalRootAccess({ listOf("/storage/1234-ABCD") })
        val redirected = RedirectedRootAccess(RoutedRootAccess(helper, card), "/root", Redirects(emptyMap()))
        assertEquals(listOf("/storage/1234-ABCD"), runBlocking { redirected.cards() })
        assertEquals(emptyList(), runBlocking { LocalRootAccess().cards() })
    }
}
