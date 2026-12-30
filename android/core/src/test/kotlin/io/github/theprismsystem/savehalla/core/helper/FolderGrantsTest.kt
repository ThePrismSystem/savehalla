package io.github.theprismsystem.savehalla.core.helper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FolderGrantsTest {
    private val tree = "content://com.android.externalstorage.documents/tree/"
    private val dump =
        """
        ACTIVITY MANAGER URI PERMISSIONS (dumpsys activity permissions)
          Granted Uri Permissions:
          * UID 10067 holds:
            UriPermission{173903c content://downloads/all_downloads/7 [user 0]}
              targetUserId=0 sourcePkg=com.android.providers.downloads targetPkg=com.retroarch
          * UID 10147 holds:
            UriPermission{efe571a ${tree}6B10-F074%3Aroms%2Fpsp [user 0] [prefix]}
              targetUserId=0 sourcePkg=com.android.externalstorage targetPkg=org.ppsspp.ppsspp
              mode=0x3 owned=0x0 global=0x0 persistable=0x3 persisted=0x3 persistedCreate=1797986066633
            UriPermission{8f1324b ${tree}primary%3ARA [user 0] [prefix]}
              targetUserId=0 sourcePkg=com.android.externalstorage targetPkg=com.retroarch
        """.trimIndent()

    @Test
    fun givesTheFoldersOfOneApp() {
        assertEquals(setOf("${tree}6B10-F074%3Aroms%2Fpsp"), FolderGrants.treesIn(dump, "org.ppsspp.ppsspp"))
        assertEquals(setOf("${tree}primary%3ARA"), FolderGrants.treesIn(dump, "com.retroarch"))
        assertEquals(emptySet(), FolderGrants.treesIn(dump, "com.retroarch.aarch64"))
    }

    @Test
    fun anythingElseSaysNothing() {
        assertNull(FolderGrants.treesIn("Can't find service: activity", "com.retroarch"))
    }
}
