package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PathPolicyTest {
    private val root: File = Files.createTempDirectory("policy").toFile().canonicalFile
    private val policy =
        PathPolicy(
            packages = setOf("pkg"),
            volumes = listOf(Volume("/storage/emulated/0", "/data/media/0")),
            rootPrefix = root.path,
        )

    init {
        File(root, "data/data/pkg/files").mkdirs()
        File(root, "data/data/other/files").mkdirs()
        File(root, "data/data/pkg2").mkdirs()
        File(root, "data/media/0/Android/data/pkg/files").mkdirs()
        File(root, "etc").mkdirs()
        File(root, "etc/passwd").writeText("secret")
    }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun allowsAndroidDataOfWatchedPackage() {
        val file = policy.check("/data/media/0/Android/data/pkg/files/x")
        assertEquals(File(root, "data/media/0/Android/data/pkg/files/x"), file)
    }

    @Test
    fun allowsPrivateFolder() {
        assertEquals(File(root, "data/data/pkg/files"), policy.check("/data/data/pkg/files"))
    }

    @Test
    fun allowsTheRootItself() {
        assertEquals(File(root, "data/data/pkg"), policy.check("/data/data/pkg"))
    }

    @Test
    fun mapsFuseToBacking() {
        val file = policy.check("/storage/emulated/0/Android/data/pkg/files/x")
        assertEquals(File(root, "data/media/0/Android/data/pkg/files/x"), file)
    }

    @Test
    fun rejectsOtherPackage() {
        assertFailsWith<PathRejected> { policy.check("/data/data/other/files") }
    }

    @Test
    fun rejectsDotDot() {
        assertFailsWith<PathRejected> { policy.check("/data/data/pkg/../other/x") }
    }

    @Test
    fun rejectsSymlinkOutOfRoot() {
        Files.createSymbolicLink(File(root, "data/data/pkg/files/link").toPath(), File(root, "etc").toPath())
        assertFailsWith<PathRejected> { policy.check("/data/data/pkg/files/link/passwd") }
    }

    @Test
    fun acceptsSpacesAndUnicode() {
        val path = "/storage/emulated/0/Android/data/pkg/files/GC/USA/Card A/01-GZLE-Pokémon.gci"
        assertEquals(
            File(root, "data/media/0/Android/data/pkg/files/GC/USA/Card A/01-GZLE-Pokémon.gci"),
            policy.check(path),
        )
    }

    @Test
    fun rejectsPrefixTrick() {
        assertFailsWith<PathRejected> { policy.check("/data/data/pkg2") }
    }

    @Test
    fun rejectsRelativePath() {
        assertFailsWith<PathRejected> { policy.check("data/data/pkg/files") }
    }

    @Test
    fun rejectsSharedStorageOutsideAndroidData() {
        assertFailsWith<PathRejected> { policy.check("/storage/emulated/0/Download/x") }
    }

    @Test
    fun rejectsNulCharacter() {
        assertFailsWith<PathRejected> { policy.check("/data/data/pkg/files/a\u0000b") }
    }

    @Test
    fun defaultVolumesIncludeSdCards() {
        val volumes = Volume.defaults(listOf("1234-ABCD"))
        assertEquals(
            listOf(
                Volume("/storage/emulated/0", "/data/media/0"),
                Volume("/storage/1234-ABCD", "/mnt/media_rw/1234-ABCD"),
            ),
            volumes,
        )
    }
}
