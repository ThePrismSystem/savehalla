package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.romm.RommException
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a run hands sigil besides the files, and what it does with a question sigil has. */
class EmulatorSyncAnswersTest : EmulatorSyncFixture() {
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
