package io.github.theprismsystem.savehalla.packed

import com.nendo.sigil.SigilReadable
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.PackedSaves
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.files.PlainFileAccess
import io.github.theprismsystem.savehalla.files.TimedFileAccess
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

class FolderPackerTest {
    private val saves = DefinitionLoader.packed.getValue("hakux")
    private val dir: File = Files.createTempDirectory("hakux").toFile()
    private val drive = File(dir, "Partition1").apply { mkdirs() }
    private val game = GameIdentity("xbox", "MS-100", "4D530064", "MS-100", 0)
    private val time = 1_766_000_000_000L

    private val collector = FolderCollector(saves) { PlainFileAccess }
    private val restorer = FolderRestorer(saves) { PlainFileAccess }

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    private fun file(
        path: String,
        text: String,
        at: Long = time,
    ) = File(drive, path).apply {
        parentFile.mkdirs()
        writeText(text)
        setLastModified(at)
    }

    private fun listing() =
        drive
            .walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(drive).path }
            .toList()

    private fun request(state: ByteArray? = null) =
        CollectRequest(game, "hakux", "/games/halo.iso", drive.path, listing(), emptyMap(), null, state)

    private fun collect(state: ByteArray? = null): CollectResult.Collected =
        assertIs<CollectResult.Collected>(collector.collect(request(state), File(dir, "unit.zip")))

    @Test
    fun theUnitHoldsTheGamesFoldersWithTheirTimes() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        file("UDATA/4d530064/0001/SaveMeta.xbx", "save", time + 2_000)
        file("TDATA/4d530064/cache.bin", "cache")
        file("UDATA/4d530065/TitleMeta.xbx", "other game")
        val unit = collect()
        assertEquals("4d530064.zip", unit.artifact)
        assertEquals("6f63dba96a66e6828b509179c0ed2132", unit.contentHash)
        val times =
            ZipFile(File(dir, "unit.zip")).use { zip ->
                zip.entries().toList().associate {
                    it.name to
                        it.lastModifiedTime.toMillis()
                }
            }
        assertEquals(time + 2_000, times["UDATA/4d530064/0001/SaveMeta.xbx"])
        assertEquals(3, times.size)
    }

    @Test
    fun aRedirectedFileIsPackedAndPutBack() {
        val card = PackedSaves(listOf("mc0/{save_id}*/"))
        val ps2 = GameIdentity("ps2", "SLUS-20152", "BASLUS-20152", "SLUS_201.52", 0)
        val moved = File(dir, "moved")
        file("../moved/BASLUS-20152A/icon.sys", "icon")
        file("../moved/BASLUS-20152/data", "data")
        file("../moved/BASLUS-20999/data", "other")
        val listing = listOf("A/icon.sys", "/data").map { "mc0/BASLUS-20152$it" } + "mc0/BASLUS-20999/data"
        val request =
            request().copy(game = ps2, listing = listing, redirects = mapOf("mc0" to moved.path))
        val unit = File(dir, "unit.zip")
        val sent = assertIs<CollectResult.Collected>(FolderCollector(card) { PlainFileAccess }.collect(request, unit))
        assertEquals("baslus-20152.zip", sent.artifact)
        File(moved, "BASLUS-20152/data").writeText("changed")
        File(moved, "BASLUS-20152A/icon.sys").delete()
        val written = mutableListOf<String>()
        val restore = RestoreRequest(request, overwriteLocal = true, note = { written += it })
        assertIs<RestoreResult.Restored>(FolderRestorer(card) { PlainFileAccess }.restore(restore, unit))
        assertEquals("data", File(moved, "BASLUS-20152/data").readText())
        assertEquals("icon", File(moved, "BASLUS-20152A/icon.sys").readText())
        assertEquals("other", File(moved, "BASLUS-20999/data").readText())
        assertEquals(2, written.count { it.startsWith(moved.path) })
        assertFalse(File(drive, "mc0").exists())
    }

    @Test
    fun aFileKeepsItsSpellingAndIsntRemovedByAnotherOne() {
        val scumm = PackedSaves(listOf("{title_id}.*"), unitId = "game")
        val monkey = GameIdentity("scummvm", "monkey", "monkey", "monkey", 0)
        file("monkey.s00", "here")
        file("monkey.s01", "gone")
        val request = request().copy(game = monkey, listing = listing().map { it.replace("monkey.s00", "MONKEY.S00") })
        val unit = File(dir, "unit.zip")
        FolderUnit.write(listOf(FolderUnit.Entry("game.s00", "new".encodeToByteArray(), time)), unit)
        val removed = mutableListOf<String>()
        val access =
            object : TimedFileAccess by PlainFileAccess {
                override fun remove(
                    root: String,
                    path: String,
                ) = true.also { removed += path }
            }
        assertIs<RestoreResult.Restored>(FolderRestorer(scumm) { access }.restore(RestoreRequest(request, true), unit))
        assertEquals("new", File(drive, "MONKEY.S00").readText())
        assertEquals(listOf("monkey.s01"), removed)
    }

    @Test
    fun aSaveFolderThatTheUnitDoesntHaveGoesWithItsFiles() {
        val card = PackedSaves(listOf("mc0/{save_id}*/"))
        val ps2 = GameIdentity("ps2", "SLUS-20152", "BASLUS-20152", "SLUS_201.52", 0)
        file("mc0/BASLUS-20152A/icon.sys", "icon")
        file("mc0/BASLUS-20152B/a/data", "data")
        val unit = File(dir, "unit.zip")
        val entry = FolderUnit.Entry("mc0/BASLUS-20152A/icon.sys", "new".encodeToByteArray(), time)
        FolderUnit.write(listOf(entry), unit)
        val request = request().copy(game = ps2)
        assertIs<RestoreResult.Restored>(
            FolderRestorer(card) { PlainFileAccess }.restore(RestoreRequest(request, true), unit),
        )
        assertEquals(listOf("BASLUS-20152A"), File(drive, "mc0").list().orEmpty().toList())
    }

    @Test
    fun aGameWithoutSavesHasNone() {
        file("UDATA/4d530065/TitleMeta.xbx", "other game")
        assertIs<CollectResult.NoSaves>(collector.collect(request(), File(dir, "unit.zip")))
    }

    @Test
    fun savesUnchangedSinceTheLastUploadAreNotChanged() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        val first = collect()
        assertEquals(SaveChange.UNCHANGED, collect(first.state).change)
    }

    @Test
    fun restoreReplacesTheFoldersAndKeepsTimes() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        file("UDATA/4d530064/0001/SaveMeta.xbx", "save", time + 2_000)
        val synced = collect()
        val unit = File(dir, "unit.zip").copyTo(File(dir, "from-romm.zip"))
        File(drive, "UDATA/4d530064/0001/SaveMeta.xbx").writeText("played since")
        file("UDATA/4d530064/0002/SaveMeta.xbx", "a newer slot")

        val result = restorer.restore(RestoreRequest(request(synced.state), overwriteLocal = true), unit)

        assertIs<RestoreResult.Restored>(result)
        assertEquals("save", File(drive, "UDATA/4d530064/0001/SaveMeta.xbx").readText())
        assertEquals(time + 2_000, File(drive, "UDATA/4d530064/0001/SaveMeta.xbx").lastModified())
        assertFalse(File(drive, "UDATA/4d530064/0002/SaveMeta.xbx").exists())
    }

    @Test
    fun writeErrorRefusesWithIo() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        file("UDATA/4d530064/save/game.sav", "progress")
        val synced = collect()
        val unit = File(dir, "unit.zip").copyTo(File(dir, "from-romm.zip"))
        val written = mutableListOf<String>()
        val failing =
            object : TimedFileAccess by PlainFileAccess {
                override fun write(
                    root: String,
                    path: String,
                    content: InputStream,
                    mtimeMs: Long,
                ) {
                    if (written.isNotEmpty()) throw IOException("helper gone")
                    written += path
                    PlainFileAccess.write(root, path, content, mtimeMs)
                }
            }
        val noted = mutableListOf<String>()
        val request = RestoreRequest(request(synced.state), overwriteLocal = true) { noted += it }

        val result = FolderRestorer(saves) { failing }.restore(request, unit)

        val refused = assertIs<RestoreResult.Refused>(result)
        assertEquals("helper gone", assertIs<Refusal.Io>(refused.why).problem)
        // Every file is noted before it's written, so the safety copy knows what to undo.
        assertEquals(1, written.size)
        assertEquals(2, noted.size)
    }

    @Test
    fun restoreKeepsTheDrivesOwnSpelling() {
        file("udata/4D530064/TitleMeta.xbx", "meta")
        val synced = collect()
        val unit = File(dir, "unit.zip").copyTo(File(dir, "from-romm.zip"))
        restorer.restore(RestoreRequest(request(synced.state), overwriteLocal = true), unit)
        assertEquals(listOf("udata/4D530064/TitleMeta.xbx"), listing())
    }

    @Test
    fun localChangesSinceTheLastSyncAreAConflict() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        val synced = collect()
        val unit = File(dir, "unit.zip").copyTo(File(dir, "from-romm.zip"))
        File(drive, "UDATA/4d530064/TitleMeta.xbx").writeText("played since")

        val result = restorer.restore(RestoreRequest(request(synced.state), overwriteLocal = false), unit)

        assertEquals(RestoreResult.Conflict, result)
        assertEquals("played since", File(drive, "UDATA/4d530064/TitleMeta.xbx").readText())
    }

    @Test
    fun aUnitWithAnotherGamesFilesIsRefused() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        val other = File(dir, "other.zip")
        FolderUnit.write(listOf(FolderUnit.Entry("UDATA/4d530065/x", byteArrayOf(1), time)), other)
        assertIs<RestoreResult.Refused>(restorer.restore(RestoreRequest(request(), overwriteLocal = true), other))
        assertEquals("meta", File(drive, "UDATA/4d530064/TitleMeta.xbx").readText())
    }

    @Test
    fun aUnitSignedForNoConsoleLeavesTheSave() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        val locked = File(dir, "locked.zip")
        ZipOutputStream(locked.outputStream()).use { zip ->
            zip.setComment("sigil xbox-locked-zero")
            zip.putNextEntry(ZipEntry("UDATA/4d530064/TitleMeta.xbx"))
            zip.write(1)
        }
        val result = restorer.restore(RestoreRequest(request(), overwriteLocal = true), locked)
        assertEquals(RestoreResult.Refused(Refusal.SignedElsewhere), result)
        assertEquals("meta", File(drive, "UDATA/4d530064/TitleMeta.xbx").readText())
    }

    @Test
    fun aUnitWithoutFilesLeavesTheSave() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        val empty = File(dir, "empty.zip")
        FolderUnit.write(emptyList(), empty)
        assertIs<RestoreResult.Refused>(restorer.restore(RestoreRequest(request(), overwriteLocal = true), empty))
        assertEquals("meta", File(drive, "UDATA/4d530064/TitleMeta.xbx").readText())
    }

    @Test
    fun eachFileIsNotedBeforeItsWritten() {
        file("udata/4D530064/TitleMeta.xbx", "meta")
        val unit = File(dir, "newer.zip")
        FolderUnit.write(
            listOf("UDATA/4d530064/TitleMeta.xbx", "UDATA/4d530064/0001/SaveMeta.xbx").map {
                FolderUnit.Entry(it, "newer".encodeToByteArray(), time)
            },
            unit,
        )
        val noted = mutableMapOf<String, Boolean>()
        val request = RestoreRequest(request(), overwriteLocal = true) { noted[it] = File(it).exists() }
        assertIs<RestoreResult.Restored>(restorer.restore(request, unit))
        assertEquals(
            mapOf(
                "${drive.path}/udata/4D530064/TitleMeta.xbx" to true,
                "${drive.path}/udata/4D530064/0001/SaveMeta.xbx" to false,
            ),
            noted,
        )
    }

    @Test
    fun theDriveHasTwoSaveFoldersAndNoCardsOrProfiles() {
        assertEquals(listOf("UDATA", "TDATA"), collector.subdirs("hakux"))
        assertEquals(emptyList(), collector.cardIds("hakux", drive.path, drive.path))
    }

    /** As when its SD card is pulled out. The rest would go up as a whole save. */
    @Test
    fun aFileGoneBeforeItIsReadFailsTheSave() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        file("UDATA/4d530064/0001/SaveMeta.xbx", "save")
        val unit = File(dir, "unit.zip")
        val synced = collect()
        val listed = request(synced.state)
        File(drive, "UDATA/4d530064/0001/SaveMeta.xbx").delete()
        val refused = assertIs<CollectResult.Refused>(collector.collect(listed, File(dir, "again.zip")))
        assertEquals("UDATA/4d530064/0001/SaveMeta.xbx is gone", assertIs<Refusal.Io>(refused.why).problem)
        // For a pull, it is a change here as any other.
        assertIs<RestoreResult.Conflict>(restorer.restore(RestoreRequest(listed, overwriteLocal = false), unit))
    }

    @Test
    fun aPullOntoAnUnchangedDriveNeedsNoAsking() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        val synced = collect()
        val newer = File(dir, "newer.zip")
        FolderUnit.write(
            listOf(
                FolderUnit.Entry("UDATA/4d530064/TitleMeta.xbx", "newer".encodeToByteArray(), time),
                FolderUnit.Entry("TDATA/4d530064/cache.bin", "cache".encodeToByteArray(), time),
            ),
            newer,
        )

        val result = restorer.restore(RestoreRequest(request(synced.state), overwriteLocal = false), newer)

        assertIs<RestoreResult.Restored>(result)
        assertEquals("newer", File(drive, "UDATA/4d530064/TitleMeta.xbx").readText())
        assertEquals("cache", File(drive, "TDATA/4d530064/cache.bin").readText())
    }

    @Test
    fun aFileThatCantBeReadIsAProblemOfItsGameOnly() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        val failing = { error: IOException ->
            object : TimedFileAccess by PlainFileAccess {
                override fun open(
                    root: String,
                    path: String,
                ): SigilReadable = throw error
            }
        }
        val unit = File(dir, "unit.zip")
        val refused = FolderCollector(saves) { failing(IOException("busy")) }.collect(request(), unit)
        assertEquals("busy", assertIs<Refusal.Io>(assertIs<CollectResult.Refused>(refused).why).problem)
        // Without the helper, no game can be read.
        val lost = FolderCollector(saves) { failing(HelperGone()) }
        assertFailsWith<HelperGone> { lost.collect(request(), unit) }
    }

    @Test
    fun eachFileIsReachedByWhereItReallyIs() {
        val reached = mutableListOf<String>()
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        val moved = File(dir, "moved").apply { mkdirs() }
        File(moved, "cache.bin").writeText("cache")
        val request =
            request().copy(
                listing = listOf("UDATA/4d530064/TitleMeta.xbx", "TDATA/4d530064/cache.bin"),
                redirects = mapOf("TDATA/4d530064" to moved.path),
            )
        val collector = FolderCollector(saves) { PlainFileAccess.also { _ -> reached += it } }
        assertIs<CollectResult.Collected>(collector.collect(request, File(dir, "unit.zip")))
        assertEquals(setOf("${drive.path}/UDATA/4d530064/TitleMeta.xbx", "${moved.path}/cache.bin"), reached.toSet())
    }

    @Test
    fun eachFolderKeepsTheSpellingItHas() {
        file("udata/4D530064/Slot/save.bin", "old")
        val unit = File(dir, "newer.zip")
        val names = listOf("slot/save.bin", "slot/More/new.bin", "Other/new.bin").map { "UDATA/4d530064/$it" }
        FolderUnit.write(names.map { FolderUnit.Entry(it, "new".encodeToByteArray(), time) }, unit)
        assertIs<RestoreResult.Restored>(restorer.restore(RestoreRequest(request(), overwriteLocal = true), unit))
        val expected = listOf("Slot/save.bin", "Slot/More/new.bin", "Other/new.bin").map { "udata/4D530064/$it" }
        assertEquals(expected.toSet(), listing().toSet())
    }

    @Test
    fun aFileThatCantBeRemovedStopsTheRestore() {
        file("UDATA/4d530064/TitleMeta.xbx", "meta")
        file("UDATA/4d530064/0002/SaveMeta.xbx", "an old slot")
        val unit = File(dir, "newer.zip")
        val entry = FolderUnit.Entry("UDATA/4d530064/TitleMeta.xbx", "newer".encodeToByteArray(), time)
        FolderUnit.write(listOf(entry), unit)
        val stuck =
            object : TimedFileAccess by PlainFileAccess {
                override fun remove(
                    root: String,
                    path: String,
                ) = false
            }
        val result = FolderRestorer(saves) { stuck }.restore(RestoreRequest(request(), overwriteLocal = true), unit)
        assertIs<Refusal.Io>(assertIs<RestoreResult.Refused>(result).why)
    }
}
