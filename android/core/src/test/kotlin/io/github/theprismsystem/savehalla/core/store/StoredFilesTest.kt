package io.github.theprismsystem.savehalla.core.store

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.upgraded
import io.github.theprismsystem.savehalla.core.data.DataChoice
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.ShareRecords
import io.github.theprismsystem.savehalla.core.status.PendingAnswers
import io.github.theprismsystem.savehalla.core.status.WaitingUploads
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.CopyTrust
import io.github.theprismsystem.savehalla.core.sync.KeptCopy
import io.github.theprismsystem.savehalla.core.sync.RefreshTimes
import io.github.theprismsystem.savehalla.core.update.UpdateState
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The files each release left on players' devices still load. Add a folder for each release that changes one. */
class StoredFilesTest {
    private val dir: File = Files.createTempDirectory("stored").toFile()
    private val releases = listOf("alpha.1", "alpha.2", "alpha.3", "beta.1")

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
        val latest = read("alpha.3", "library.json", LibraryIndex.serializer()).games.single()
        assertEquals(setOf("org.dolphinemu.dolphinemu"), latest.savedIn)
        assertEquals(9, latest.contentSize)
    }

    @Test
    fun alphaThreesRecordsAreUnchanged() {
        val records = read("alpha.3", "records.json", SyncRecords.serializer(), SyncRecords::upgraded)
        val pkg = "org.dolphinemu.dolphinemu"
        val luigi = GameKey(pkg, "/games/Luigi.iso")
        assertEquals(mapOf("StateSaves/GLME01.s01" to StateRecord(1, "s1", "r1")), records.games.getValue(luigi).states)
        assertEquals(
            Choice.KEEP_ROMM,
            records.answers.values
                .single()
                .choice,
        )
        assertEquals(mapOf(GameKey(pkg, "/games/Wario.iso") to "/safety/1"), records.pendingPutBacks)
        assertEquals(setOf(LeftOut.NO_CORE_INFO), records.leftOut.values.toSet())
        assertEquals("AQ==", records.sigilState.values.single())
    }

    @Test
    fun rommsGamesAreKeptForWhenItIsDown() {
        val cache = read("alpha.3", "catalog.json", CatalogCache.serializer())
        assertEquals("Luigi.iso", cache.roms.single().fsName)
        assertEquals(setOf(4L), cache.roms.single().sizes)
        assertEquals(setOf(7), cache.saved)
    }

    /** Each file of beta.1 has all its fields filled. One that is renamed or dropped loses what the player had. */
    @Test
    fun betaOnesFilesKeepEveryField() {
        kept("records.json", SyncRecords.serializer(), SyncRecords::upgraded)
        kept("settings.json", Settings.serializer())
        kept("library.json", LibraryIndex.serializer())
        kept("answers.json", MatchAnswers.serializer())
        kept("refresh-times.json", RefreshTimes.serializer())
        kept("catalog.json", CatalogCache.serializer())
        kept("pending-answers.json", PendingAnswers.serializer())
        kept("waiting-uploads.json", WaitingUploads.serializer())
        kept("share.json", ShareRecords.serializer())
        kept("uploads.json", UploadRecords.serializer())
        kept("updates.json", UpdateState.serializer())
        kept("copy-trust.json", CopyTrust.serializer())
        kept("data-folder.json", DataChoice.serializer())
    }

    private fun <T> kept(
        name: String,
        serializer: KSerializer<T>,
        upgrade: (T) -> T = { it },
    ) {
        val value = read("beta.1", name, serializer, upgrade)
        val again = File(dir, "again-$name")
        JsonFileStore(again, serializer) { value }.write(value)
        val before = Json.parseToJsonElement(checkNotNull(javaClass.getResource("/stored/beta.1/$name")).readText())
        assertHolds(before, Json.parseToJsonElement(again.readText()), name)
    }

    /** Whether [now] has all that [before] has. It can have more, such as a field added since. */
    private fun assertHolds(
        before: JsonElement,
        now: JsonElement?,
        at: String,
    ) {
        when (before) {
            is JsonObject -> before.forEach { (key, value) -> assertHolds(value, (now as JsonObject)[key], "$at/$key") }
            is JsonArray -> {
                assertEquals(before.size, (now as JsonArray).size, at)
                before.forEachIndexed { index, value -> assertHolds(value, now[index], "$at/$index") }
            }
            else -> assertEquals(before, now, at)
        }
    }

    @Test
    fun betaOnesBackupsCanBePutBack() {
        val folder = File(dir, "1-0123456789ab")
        File(folder, "GC/USA/Card A").mkdirs()
        File(folder, "GC/USA/Card A/01-GLME.gci").writeText("abc")
        File(folder, "savehalla-moved").mkdirs()
        File(folder, "savehalla-moved/1").writeText("def")
        File(folder, "manifest.json")
            .writeText(checkNotNull(javaClass.getResource("/stored/beta.1/manifest.json")).readText())
        val manifest = assertNotNull(KeptCopy(folder).whole(read = true))
        assertEquals("/games/Luigi.iso", manifest.game)
        assertEquals(
            mapOf(
                "GC/USA/Card A/01-GLME.gci" to "/data/GC/USA/Card A/01-GLME.gci",
                "savehalla-moved/1" to "/other/x.sav",
            ),
            manifest.origins,
        )
    }
}
