package io.github.theprismsystem.savehalla.core.store

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.upgraded
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.serialization.KSerializer
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The files each release left on players' devices still load. Add a folder for each release that changes one. */
class StoredFilesTest {
    private val dir: File = Files.createTempDirectory("stored").toFile()
    private val releases = listOf("alpha.1", "alpha.2")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun <T> read(
        release: String,
        name: String,
        serializer: KSerializer<T>,
        upgrade: (T) -> T = { it },
    ): T {
        val file = File(dir, "$release-$name")
        file.writeText(checkNotNull(javaClass.getResource("/stored/$release/$name")).readText())
        return JsonFileStore(file, serializer, upgrade, { error("$release's $name started over") }) {
            error("$release's $name is missing")
        }.read()
    }

    @Test
    fun recordsKeepWhatWasSynced() {
        val pkg = "org.dolphinemu.dolphinemu"
        releases.forEach { release ->
            val records = read(release, "records.json", SyncRecords.serializer(), SyncRecords::upgraded)
            val luigi = records.games.getValue(GameKey(pkg, "/games/Luigi.iso"))
            assertEquals("c1", luigi.contentHash, release)
            assertEquals("RomM answered 400", luigi.problem, release)
            assertEquals(mapOf(pkg to "/data"), records.saveRoots, release)
            assertEquals(1, records.conflicts.size, release)
        }
    }

    @Test
    fun settingsKeepThePlayersChoices() {
        releases.forEach { release ->
            val settings = read(release, "settings.json", Settings.serializer())
            assertEquals(SyncMode.TWO_WAY, settings.mode, release)
            assertEquals(5, settings.keepVersions, release)
            assertEquals("dev-1", settings.signedIn?.deviceId, release)
        }
    }

    @Test
    fun theLibraryKeepsItsGames() {
        releases.forEach { release ->
            val games = read(release, "library.json", LibraryIndex.serializer()).games
            assertEquals("GLME", games.single().identity?.saveId, release)
        }
    }
}
