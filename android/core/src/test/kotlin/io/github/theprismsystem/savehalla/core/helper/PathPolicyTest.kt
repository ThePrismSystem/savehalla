package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PathPolicyTest {
    private val root: File = Files.createTempDirectory("policy").toFile().canonicalFile
    private val policy =
        PathPolicy(
            packages = setOf("org.pkg"),
            volumes = listOf(Volume("/storage/emulated/0", "/data/media/0")),
            rootPrefix = root.path,
        )

    init {
        File(root, "data/data/org.pkg/files").mkdirs()
        File(root, "data/data/other/files").mkdirs()
        File(root, "data/data/org.pkg2").mkdirs()
        File(root, "data/media/0/Android/data/org.pkg/files").mkdirs()
        File(root, "etc").mkdirs()
        File(root, "etc/passwd").writeText("secret")
    }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun emptyAndDotDotPackagesAreRefused() {
        val wide =
            PathPolicy(
                packages = setOf("", "..", "../system", "../../etc", "org.pkg/../other"),
                volumes = listOf(Volume("/storage/emulated/0", "/data/media/0")),
                rootPrefix = root.path,
            )
        listOf(
            "/data/data/other/files/x",
            "/data/system/packages.list",
            "/etc/passwd",
            "/data/media/0/Android/data/other/files/x",
            "/storage/emulated/0/Android/x",
        ).forEach { assertFailsWith<PathRejected>(it) { wide.check(it) } }
    }

    @Test
    fun allowsAndroidDataOfWatchedPackage() {
        val file = policy.check("/data/media/0/Android/data/org.pkg/files/x")
        assertEquals(File(root, "data/media/0/Android/data/org.pkg/files/x"), file)
    }

    @Test
    fun allowsPrivateFolder() {
        assertEquals(File(root, "data/data/org.pkg/files"), policy.check("/data/data/org.pkg/files"))
    }

    @Test
    fun allowsTheRootItself() {
        assertEquals(File(root, "data/data/org.pkg"), policy.check("/data/data/org.pkg"))
    }

    @Test
    fun mapsFuseToBacking() {
        val file = policy.check("/storage/emulated/0/Android/data/org.pkg/files/x")
        assertEquals(File(root, "data/media/0/Android/data/org.pkg/files/x"), file)
    }

    @Test
    fun rejectsOtherPackage() {
        assertFailsWith<PathRejected> { policy.check("/data/data/other/files") }
    }

    @Test
    fun rejectsDotDot() {
        assertFailsWith<PathRejected> { policy.check("/data/data/org.pkg/../other/x") }
    }

    @Test
    fun rejectsSymlinkOutOfRoot() {
        Files.createSymbolicLink(File(root, "data/data/org.pkg/files/link").toPath(), File(root, "etc").toPath())
        assertFailsWith<PathRejected> { policy.check("/data/data/org.pkg/files/link/passwd") }
    }

    @Test
    fun acceptsSpacesAndUnicode() {
        val path = "/storage/emulated/0/Android/data/org.pkg/files/GC/USA/Card A/01-GZLE-Pokémon.gci"
        assertEquals(
            File(root, "data/media/0/Android/data/org.pkg/files/GC/USA/Card A/01-GZLE-Pokémon.gci"),
            policy.check(path),
        )
    }

    @Test
    fun rejectsPrefixTrick() {
        assertFailsWith<PathRejected> { policy.check("/data/data/org.pkg2") }
    }

    @Test
    fun rejectsRelativePath() {
        assertFailsWith<PathRejected> { policy.check("data/data/org.pkg/files") }
    }

    @Test
    fun rejectsSharedStorageOutsideAndroidData() {
        assertFailsWith<PathRejected> { policy.check("/storage/emulated/0/Download/x") }
    }

    @Test
    fun rejectsNulCharacter() {
        assertFailsWith<PathRejected> { policy.check("/data/data/org.pkg/files/a\u0000b") }
    }

    @Test
    fun defaultVolumesIncludeSdCards() {
        val volumes = Volume.defaults(listOf("1234-ABCD"))
        assertEquals(
            listOf(
                Volume("/storage/emulated/0", "/data/media/0"),
                // An SD card's FAT or exFAT keeps no owners or labels.
                Volume("/storage/1234-ABCD", "/mnt/media_rw/1234-ABCD", ownerless = true),
            ),
            volumes,
        )
    }

    @Test
    fun rejectsALinkIntoAnotherAllowedPackage() {
        val both = PathPolicy(setOf("org.pkg", "org.other"), emptyList(), root.path)
        val theirs = File(root, "data/data/org.other/files").also { it.mkdirs() }
        Files.createSymbolicLink(File(root, "data/data/org.pkg/files/theirs").toPath(), theirs.toPath())
        assertFailsWith<PathRejected> { both.check("/data/data/org.pkg/files/theirs/save") }
        assertEquals(File(theirs, "save"), both.check("/data/data/org.other/files/save"))
        // `..` is taken as written, before any link.
        assertEquals(File(theirs, "save"), both.check("/data/data/org.pkg/../org.other/files/save"))
    }

    @Test
    fun followsALinkBetweenAPackagesOwnFolders() {
        File(root, "data/user").mkdirs()
        Files.createSymbolicLink(File(root, "data/user/0").toPath(), File(root, "data/data").toPath())
        val linked = PathPolicy(setOf("org.pkg"), listOf(Volume("/storage/emulated/0", "/data/media/0")), root.path)
        val shared = File(root, "data/media/0/Android/data/org.pkg/files")
        Files.createSymbolicLink(File(root, "data/data/org.pkg/shared").toPath(), shared.toPath())
        assertEquals(File(shared, "x"), linked.check("/data/user/0/org.pkg/shared/x"))
    }

    private val card = "mnt/media_rw/1234-ABCD/Android/data/org.pkg"
    private val withCard by lazy { PathPolicy(setOf("org.pkg"), Volume.defaults(listOf("1234-ABCD")), root.path) }

    /** Puts a link to [target] in the place of the package's folder in internal storage. */
    private fun linkInternal(target: File) {
        val folder = File(root, "data/media/0/Android/data/org.pkg")
        folder.deleteRecursively()
        Files.createSymbolicLink(folder.toPath(), target.toPath())
    }

    @Test
    fun aLinkInPlaceOfAPackagesFolderIsRefusedWithTheWayOut() {
        linkInternal(File(root, "etc"))
        listOf("", "/passwd", "/files").forEach {
            val e =
                assertFailsWith<PathRejected>(it) {
                    withCard.check("/storage/emulated/0/Android/data/org.pkg$it")
                }
            val said = e.message.orEmpty()
            assertTrue(said.startsWith("/storage/emulated/0/Android/data/org.pkg is a link to another place"), said)
        }
        assertFailsWith<PathRejected> { withCard.check("/etc/passwd") }
        // The private folder is no link and has nothing to do with it.
        withCard.check("/data/data/org.pkg/files")
    }

    @Test
    fun aLinkedPrivateFolderIsNamedByItsOwnPath() {
        File(root, "data/data/org.pkg").deleteRecursively()
        Files.createSymbolicLink(File(root, "data/data/org.pkg").toPath(), File(root, "etc").toPath())
        val e = assertFailsWith<PathRejected> { withCard.check("/data/data/org.pkg/passwd") }
        assertTrue(e.message.orEmpty().startsWith("/data/data/org.pkg is a link"), e.message)
    }

    @Test
    fun aFolderLinkedToThePackagesOwnFolderOnTheCardIsServed() {
        val saves = File(root, "$card/files").also { it.mkdirs() }
        // By the path root uses, and by the path apps see, where the card shows the same files.
        File(root, "storage/1234-ABCD/Android/data/org.pkg/files").mkdirs()
        listOf(card, "storage/1234-ABCD/Android/data/org.pkg").forEach { target ->
            linkInternal(File(root, target))
            val file = withCard.check("/storage/emulated/0/Android/data/org.pkg/files/x")
            assertEquals(File(saves, "x"), file, target)
            assertEquals(File(root, card), withCard.rootOf(file))
            assertTrue(withCard.ownerless(file))
        }
    }

    @Test
    fun aLinkToAnotherFolderOfTheCardIsRefused() {
        File(root, "storage/1234-ABCD/Saves").mkdirs()
        linkInternal(File(root, "storage/1234-ABCD/Saves"))
        assertFailsWith<PathRejected> { withCard.check("/storage/emulated/0/Android/data/org.pkg/x") }
    }
}
