package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentifier
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** From the scan to the match: a .gdi names tracks, not a game, so many games have the very same one. */
class SheetHashTest {
    private val dir: File = Files.createTempDirectory("sheets").toFile()
    private val sheet = "3\n1 0 4 2352 track01.bin 0\n2 600 0 2352 track02.raw 0\n3 45000 4 2352 track03.bin 0\n"
    private val identifier =
        object : GameIdentifier {
            override val version = "1"

            override fun identify(
                path: String,
                platform: String?,
            ) = GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0)
        }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun aSheetOfAnotherGameIsNotAMatch() {
        val folder = File(dir, "Sonic Adventure").apply { mkdirs() }
        File(folder, "disc.gdi").writeText(sheet)
        listOf("track01.bin", "track02.raw", "track03.bin").forEach { File(folder, it).writeText("sonic $it") }
        val scanner = LibraryScanner(DefinitionLoader.loadAll().filter { it.id == "flycast" }, identifier)
        val listed = scanner.scan(listOf(dir), LibraryIndex(emptyList())).games.single()
        val game = scanner.reader.open(listed)
        val hash = FileHasher.hash(File(folder, "disc.gdi"))
        val crazyTaxi =
            CatalogRom(
                5,
                "Crazy Taxi",
                "Crazy Taxi (USA)",
                "dc",
                "MK-51035",
                emptyList(),
                null,
                setOf(hash.md5, hash.sha1),
            )
        val result =
            Matcher(
                ensureHashes = scanner.reader::ensureHashes,
            ).match(game, RommCatalog(listOf(crazyTaxi)), MatchAnswers())
        assertEquals(MatchResult.NotInRomm, result)
    }
}
