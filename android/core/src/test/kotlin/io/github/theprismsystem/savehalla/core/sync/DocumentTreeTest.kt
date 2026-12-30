package io.github.theprismsystem.savehalla.core.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DocumentTreeTest {
    private val base = "content://com.android.externalstorage.documents/tree/"

    @Test
    fun primaryStorageTree() {
        assertEquals("/storage/emulated/0/Azahar", DocumentTree.toPath("${base}primary%3AAzahar"))
    }

    @Test
    fun homeTreeIsDocuments() {
        // The Files app's Documents root: ExternalStorageProvider's "home" root.
        assertEquals("/storage/emulated/0/Documents/Saves", DocumentTree.toPath("${base}home%3ASaves"))
        assertEquals("/storage/emulated/0/Documents", DocumentTree.toPath("${base}home%3A"))
    }

    @Test
    fun sdCardTreeWithNestedFolder() {
        assertEquals("/storage/1A2B-3C4D/Emu/Azahar", DocumentTree.toPath("${base}1A2B-3C4D%3AEmu%2FAzahar"))
    }

    @Test
    fun documentPartIsIgnored() {
        assertEquals(
            "/storage/emulated/0/Azahar",
            DocumentTree.toPath("${base}primary%3AAzahar/document/primary%3AAzahar%2Fsdmc"),
        )
    }

    @Test
    fun aLinkWithABrokenEscapeNamesNoFolder() {
        // The fuzzer's input: a settings file that says saf://t% made the read throw.
        assertNull(DocumentTree.toPath("saf://t%"))
        assertNull(DocumentTree.toPath("${base}primary%3"))
        assertNull(DocumentTree.toPath("${base}primary%zzAzahar"))
    }

    @Test
    fun rootOfAVolume() {
        assertEquals("/storage/emulated/0", DocumentTree.toPath("${base}primary%3A"))
    }

    @Test
    fun decodesSpacesAndUnicode() {
        assertEquals(
            "/storage/emulated/0/My Games/ポケモン",
            DocumentTree.toPath("${base}primary%3AMy%20Games%2F%E3%83%9D%E3%82%B1%E3%83%A2%E3%83%B3"),
        )
    }

    @Test
    fun plainPathPassesThrough() {
        assertEquals("/storage/emulated/0/citra-emu", DocumentTree.toPath("/storage/emulated/0/citra-emu"))
    }

    @Test
    fun otherProvidersAreUnknown() {
        assertNull(DocumentTree.toPath("content://com.android.providers.downloads.documents/tree/downloads"))
        assertNull(DocumentTree.toPath("relative/path"))
    }

    @Test
    fun sharedRootCanBeMoved() {
        assertEquals("/tmp/shared/Azahar", DocumentTree.toPath("${base}primary%3AAzahar", shared = "/tmp/shared"))
    }

    @Test
    fun retroArchsSafFolder() {
        assertEquals(
            "/storage/1A2B-3C4D/roms/retroarch/saves",
            DocumentTree.toPath(
                "saf://content:%2F%2Fcom.android.externalstorage.documents%2Ftree%2F" +
                    "1A2B-3C4D%253Aroms%252Fretroarch%252Fsaves",
            ),
        )
    }

    @Test
    fun retroArchsSafFolderWithAFolderUnderIt() {
        assertEquals(
            "/storage/emulated/0/RetroArch/saves/mGBA",
            DocumentTree.toPath(
                "saf://content:%2F%2Fcom.android.externalstorage.documents%2Ftree%2F" +
                    "primary%253ARetroArch/saves/mGBA",
            ),
        )
    }

    @Test
    fun safFolderOfAnotherProviderHasNoPath() {
        assertEquals(null, DocumentTree.toPath("saf://content:%2F%2Fcom.example.cloud%2Ftree%2Fsaves"))
    }

    @Test
    fun theFolderThePlayerPicked() {
        val tree = "content://com.android.externalstorage.documents/tree/1234-ABCD%3Aroms%2Fpsp"
        assertEquals("1234-ABCD:roms/psp", DocumentTree.pickedFolder(tree))
        assertEquals("1234-ABCD:roms/psp", DocumentTree.pickedFolder("$tree/document/1234-ABCD%3Aroms%2Fpsp%2Fx"))
        val saf = "saf://content:%2F%2Fcom.android.externalstorage.documents%2Ftree%2F1234-ABCD%253Aroms/saves"
        assertEquals("1234-ABCD:roms", DocumentTree.pickedFolder(saf))
        assertNull(DocumentTree.pickedFolder("/storage/1234-ABCD/roms"))
        assertNull(DocumentTree.pickedFolder("content://other/tree/x"))
        assertNull(DocumentTree.pickedFolder("saf://%zz"))
        assertNull(DocumentTree.belowVolume("$TREE%zz"))
        assertEquals("", DocumentTree.belowVolume("${TREE}1234-ABCD%3A"))
    }
}

private const val TREE = "content://com.android.externalstorage.documents/tree/"
