package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class PackagesListTest {
    private val text =
        """
        com.android.settings 1000 0 /data/user_de/0/com.android.settings platform:privapp 1065 0 1 1
        io.github.theprismsystem.savehalla 10234 0 /data/user/0/io.github.theprismsystem.savehalla default:targetSdkVersion=36 3003 0 1 1
        io.github.theprismsystem.savehalla.debug 10235 1 /data/user/0/x default 3003 0 1 1
        """.trimIndent()

    @Test
    fun findsUid() {
        assertEquals(10234, PackagesList.uidOf(text, "io.github.theprismsystem.savehalla"))
    }

    @Test
    fun missingIsNull() {
        assertNull(PackagesList.uidOf(text, "com.example.missing"))
    }

    @Test
    fun lookUpTellsMissingFromUnreadable() {
        val list = File.createTempFile("packages", ".list").apply { writeText(text) }
        assertEquals(PackagesList.Lookup.Found(10234), PackagesList.lookUp(list, "io.github.theprismsystem.savehalla"))
        assertEquals(PackagesList.Lookup.NotInstalled, PackagesList.lookUp(list, "com.example.missing"))
        list.delete()
        assertIs<PackagesList.Lookup.Unreadable>(PackagesList.lookUp(list, "io.github.theprismsystem.savehalla"))
    }

    @Test
    fun badUidIsNull() {
        assertNull(PackagesList.uidOf("pkg notanumber 0", "pkg"))
    }

    @Test
    fun otherAppsShowOnlyOutsideAnAppsOwnView() {
        val root =
            java.nio.file.Files
                .createTempDirectory("view")
                .toFile()
        java.io.File(root, "data/data/io.github.theprismsystem.savehalla").mkdirs()
        assertEquals(false, PackagesList.showsApps(root))
        java.io.File(root, "data/data/com.android.shell").mkdirs()
        assertEquals(true, PackagesList.showsApps(root))
        root.deleteRecursively()
    }
}
