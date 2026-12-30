package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class GameFoldersTest {
    private val dir: File = Files.createTempDirectory("folders").toFile()
    private val settings = JsonFileStore(File(dir, "settings.json"), Settings.serializer()) { Settings() }
    private val times =
        JsonFileStore(File(dir, "times.json"), RefreshTimes.serializer()) { RefreshTimes(libraryMs = DAY) }
    private val folders = GameFolders(settings, times)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun anAddedFolderIsKeptOnceAndScannedAtTheNextSync() {
        folders.add("/storage/emulated/0/Games")
        folders.add("/storage/emulated/0/Games")
        assertEquals(listOf("/storage/emulated/0/Games"), settings.read().gameFolders)
        assertEquals(0, times.read().libraryMs)
    }

    @Test
    fun aRemovedFolderIsGoneAndTheLibraryScannedAgain() {
        settings.update { it.copy(gameFolders = listOf("/a", "/b")) }
        folders.remove("/a")
        assertEquals(listOf("/b"), settings.read().gameFolders)
        assertEquals(0, times.read().libraryMs)
    }

    @Test
    fun lookingAgainReadsTheFoldersAndRommsGames() {
        times.update { it.copy(catalogMs = DAY, helperStartedMs = 5) }
        folders.lookAgain()
        assertEquals(RefreshTimes(helperStartedMs = 5), times.read().copy(asked = 0))
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
