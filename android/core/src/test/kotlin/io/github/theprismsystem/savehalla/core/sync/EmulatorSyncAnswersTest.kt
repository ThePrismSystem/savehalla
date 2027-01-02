package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a run hands sigil besides the files, and what it does with a question sigil has. */
class EmulatorSyncAnswersTest : EmulatorSyncFixture() {
    @Test
    fun aSaveThatKeepsChangingIsNeverReplaced() {
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci)
        sync(twoWay = twoWay())
        remoteSaves =
            listOf(RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, dolphin.layout, "dev-2"))
        var writes = 0
        onSleep = { write(gci, "progress".repeat(++writes)) }
        answer = CollectResult.Collected("save.gci", "progress", SaveChange.CHANGED, byteArrayOf(2))
        sync(twoWay = twoWay())
        // The wait gives up after a minute. The save differs from the last sync, so the player is
        // asked.
        assertTrue(writes > 1)
        assertEquals(emptyList(), restored)
        assertEquals("progress".repeat(writes), File(root, gci).readText())
        assertEquals(1, records.read().conflicts.size)
    }

    @Test
    fun profileQuestionKeepsTheChoices() {
        write(gci)
        answer = CollectResult.Refused(Refusal.PickProfile(listOf("user1", "user2")))
        assertEquals(SyncResult.Ran(BackupOutcome.NeedsProfile(listOf("user1", "user2")), emptyList()), sync())
        assertEquals(mapOf(pkg to listOf("user1", "user2")), records.read().profileChoices)
    }

    @Test
    fun aFinishedRunTakesBackTheProfileQuestion() {
        write(gci)
        records.update { it.copy(profileChoices = mapOf(pkg to listOf("user1", "user2"), "org.other" to listOf("a"))) }
        sync()
        assertEquals(mapOf("org.other" to listOf("a")), records.read().profileChoices)
    }

    @Test
    fun thePlayersPickKeepsTheProfilesToPickAnother() {
        write(gci)
        records.update { it.copy(profileChoices = mapOf(pkg to listOf("user1", "user2"))) }
        settings.update { it.copy(profiles = mapOf(pkg to "user2")) }
        sync()
        assertEquals(mapOf(pkg to listOf("user1", "user2")), records.read().profileChoices)
    }

    @Test
    fun anAnswerToRetryKeepsTheProfileQuestion() {
        write(gci)
        records.update { it.copy(profileChoices = mapOf(pkg to listOf("user1", "user2"))) }
        uploadFailure = RommException.Http(503, null)
        sync()
        assertEquals(mapOf(pkg to listOf("user1", "user2")), records.read().profileChoices)
    }

    /** Mario Kart 7 calls its save corrupted without the empty folders it keeps there. */
    @Test
    fun emptyFoldersAreListedForSavesThatAreFolders() {
        write("Wii/title/00010000/47534845/data/save.bin")
        File(root, "Wii/title/00010000/47534845/data/replay_").mkdirs()
        identities[disc.name] = gshe.copy(platform = "wii")
        roms = mutableListOf(rom(7, "47534845", platform = "wii"))
        val wii = dolphin.copy(platforms = listOf("wii"), extensions = mapOf("wii" to listOf("iso")))
        sync(listOf(wii))
        assertEquals(
            listOf("Wii/title/00010000/47534845/data/save.bin", "Wii/title/00010000/47534845/data/replay_/"),
            requests.single().listing,
        )
    }

    @Test
    fun emptyFoldersAreLeftOutForMemoryCards() {
        write(gci)
        File(root, "GC/USA/Card B").mkdirs()
        sync()
        assertEquals(listOf(gci), requests.single().listing)
    }
}
