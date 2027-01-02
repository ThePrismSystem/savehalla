package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsFiles
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsNaming
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.Setting
import io.github.theprismsystem.savehalla.core.definitions.SettingFormat
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** Settings files and folder listings a sync can't read whole, and games it has to leave out. */
class EmulatorSyncSettingsTest : EmulatorSyncFixture() {
    private val prefs = File(dir, "shared_prefs/prefs.xml").apply { parentFile.mkdirs() }
    private val moved = File(dir, "moved").apply { mkdirs() }
    private val named =
        dolphin.copy(
            saveRootFrom = listOf(SaveRootSource(Setting(prefs.path, SettingFormat.PREFS, key = "root"))),
        )

    private fun naming(folder: String) = "<map><string name=\"root\">$folder</string></map>"

    private fun syncNamed() = sync(listOf(named))

    private fun glance() = runBlocking { glanceSync(listOf(named)).glance(pkg, access) }

    @Test
    fun aSettingThatCantBeReadStopsTheRun() {
        write(gci)
        listOf("<map><string name=", naming("content://com.example.cloud/tree/x")).forEach {
            prefs.writeText(it)
            assertFailsWith<IOException> { syncNamed() }
        }
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aPreferencesFileBeingRewrittenIsReadFromItsBackup() {
        write(gci, under = moved)
        File("${prefs.path}.bak").writeText(naming(moved.path))
        syncNamed()
        assertEquals(moved.path, requests.single().saveRoot)
        prefs.writeText("<map><string na")
        syncNamed()
        assertEquals(mapOf(pkg to moved.path), records.read().saveRoots)
    }

    @Test
    fun aFolderSettingThatIsGoneStopsOneRunBeforeTheDefaultIsUsed() {
        write(gci, under = moved)
        write(gci, "in the default folder")
        prefs.writeText(naming(moved.path))
        syncNamed()
        prefs.writeText("<map />")
        assertEquals(emptyList(), glance().seen)
        val error = assertFailsWith<IOException> { syncNamed() }
        assertEquals(
            "Dolphin's settings no longer name ${moved.path}, where its saves were. " +
                "SaveHalla looks once more, then uses ${root.path}",
            error.message,
        )
        assertEquals(mapOf(pkg to moved.path), records.read().saveRoots)
        syncNamed()
        assertEquals(root.path, requests.last().saveRoot)
        syncNamed()
        // Settled, so the next time counts as new.
        assertEquals(emptyMap(), records.read().movedRoots)
    }

    @Test
    fun gameFoldersStayWhileTheirSettingsCantBeRead() {
        write("Config/Dolphin.ini", "[General]\nISOPath0 = ${games.path}\n")
        write(gci)
        sync(listOf(withFolders))
        unreadable += "Dolphin.ini"
        assertFailsWith<IOException> { sync(listOf(withFolders)) }
        assertEquals(mapOf(pkg to listOf(games.path)), settings.read().emulatorFolders)
    }

    @Test
    fun aCutListOfGameSettingsHoldsUpTwoWaySync() {
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        val own = dolphin.copy(gameSettings = GameSettingsFiles("GameSettings", GameSettingsNaming.DOLPHIN))
        write(gci)
        write("GameSettings/GSHE01.ini", "[Core]\n")
        val folder = "${root.path}/GameSettings"
        cutFolders += folder
        val ran = assertIs<SyncResult.Ran>(sync(listOf(own), twoWay = twoWay()))
        assertEquals(true, ran.fallback?.startsWith("SaveHalla couldn't read every file in $folder."))
        // Only the look right before the upload.
        assertEquals(1, listings)
        val glances = runBlocking { glanceSync(listOf(own)).glance(pkg, access) }
        assertEquals(emptyList(), glances.seen)
        assertEquals("SaveHalla couldn't read every file in $folder.", glances.problem)
    }

    @Test
    fun aCutListOfInstalledGamesKeepsTheOnesFromBefore() {
        val installed = dolphin.copy(installedGames = listOf("Games"), folderGames = listOf("sys/marker.txt"))
        settings.update { it.copy(gameFolders = emptyList()) }
        identities["marker.txt"] = gshe
        write("Games/GSHE/sys/marker.txt", "marker")
        sync(listOf(installed))
        File(root, "Games/GSHE").deleteRecursively()
        cutFolders += "${root.path}/Games"
        val ran = assertIs<SyncResult.Ran>(sync(listOf(installed)))
        assertEquals(listOf("${root.path}/Games/GSHE"), library.read().games.map { it.path })
        assertEquals(true, ran.fallback?.contains("${root.path}/Games"))
    }

    @Test
    fun aGameWithoutAnIdIsLeftOutUntilItHasOne() {
        identities.clear()
        roms = mutableListOf(rom(7, null).copy(fsName = disc.name))
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()), sync())
        assertEquals(mapOf(GameKey(pkg, disc.path) to LeftOut.NO_ID), records.read().leftOut)
        identities[disc.name] = gshe
        now += DAY
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync())
        assertEquals(emptyMap(), records.read().leftOut)
    }

    @Test
    fun aDeletedStatesErrorGoes() {
        write("StateSaves/GSHE01.s01", "state")
        unreadable += "GSHE01.s01"
        sync()
        assertEquals(
            setOf("StateSaves/GSHE01.s01"),
            records
                .read()
                .game(pkg, disc.path)
                ?.errors
                ?.states
                ?.keys,
        )
        File(root, "StateSaves/GSHE01.s01").delete()
        sync()
        assertEquals(null, records.read().game(pkg, disc.path)?.problem)
    }

    @Test
    fun gameFoldersThatCantBeReadAreToldOf() {
        val folders = dolphin.copy(gameFolders = listOf(Setting(prefs.path, SettingFormat.PREFS, key = "games")))
        write(gci)
        prefs.writeText("<map><string name=")
        val note = assertIs<SyncResult.Ran>(sync(listOf(folders))).fallback.orEmpty()
        assertContains(note, "can't read ${prefs.path}")
        prefs.writeText("<map />")
        assertEquals(null, assertIs<SyncResult.Ran>(sync(listOf(folders))).fallback)
    }
}
