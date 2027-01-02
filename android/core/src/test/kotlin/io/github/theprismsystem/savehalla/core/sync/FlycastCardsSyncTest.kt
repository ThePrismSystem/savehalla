package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.withClaim
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Flycast makes a card for each game in A1, and one blank card for all games in A2. */
class FlycastCardsSyncTest : ShippedSyncFixture() {
    private val flycast = "com.flycast.emulator"
    private val saved =
        RommSave(5, "vmu_A1.bin", "autosave", "2026-12-23T10:00:00", "h", 20, "flycast_standalone", "dev-2", "Odin")
    private val key get() = GameKey(flycast, File(games, "Sonic.gdi").path)

    private fun twoWaySync(): SyncResult {
        settings.update { it.copy(watched = setOf(flycast), mode = SyncMode.TWO_WAY) }
        return sync(definitions, forPackage = flycast, twoWay = twoWay())
    }

    private fun card(
        name: String,
        text: String = "blank",
    ) = put("${data(flycast)}/data/$name", text)

    @BeforeTest
    fun setUp() {
        game("Sonic.gdi", GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0), "dc", id = 20)
        put("${data(flycast)}/emu.cfg", "[config]\n")
        card("dc_nvmem.bin")
        card("vmu_save_A2.bin")
        answer = CollectResult.NoSaves()
        remoteSaves = listOf(saved)
    }

    private fun theSaveComesDown() {
        twoWaySync()
        assertEquals(0 to 1, records.read().conflicts.size to restored.size)
        assertEquals(emptyMap(), records.read().withoutSave)
    }

    @Test
    fun aBlankCardForAllGamesIsNoSave() = theSaveComesDown()

    @Test
    fun aBlankCardOfTheGameIsNoSave() {
        card("MK-51000_vmu_save_A1.bin")
        blankCards += "MK-51000_vmu_save_A1.bin"
        theSaveComesDown()
    }

    /** The card for all can have a save that names no game. Sigil doesn't write over one with the same name. */
    @Test
    fun aSaveOfNoKnownGameOnTheCardForAllIsNotTheGames() {
        answer = CollectResult.NoSaves(listOf("SONICADV_SYS"))
        theSaveComesDown()
    }

    @Test
    fun aSaveOfNoKnownGameOnTheGamesOwnCardIsAskedAbout() {
        card("MK-51000_vmu_save_A1.bin")
        answer = CollectResult.NoSaves(listOf("SONICADV_SYS"))
        twoWaySync()
        assertEquals(1 to 0, records.read().conflicts.size to restored.size)
    }

    /** The save on the card has the name of RomM's. Nothing comes down until the player says whose it is. */
    @Test
    fun aSaveInTheWayIsNotFetchedAtEachSync() {
        answer = CollectResult.NoSaves(listOf("SONICADV_SYS"))
        refusal = Refusal.Exists(listOf("SONICADV_SYS"))
        twoWaySync()
        twoWaySync()
        assertEquals(1 to 1, restored.size to records.read().unclaimed.size)
        refusal = null
        records.update { it.withClaim(it.unclaimed.single(), null) }
        answer = CollectResult.NoSaves()
        twoWaySync()
        assertEquals(2, restored.size)
    }

    /** The player deletes the save in the way in its game. Another save without an owner stays on the card. */
    @Test
    fun theSaveComesDownOnceNothingIsInItsWay() {
        answer = CollectResult.NoSaves(listOf("SONICADV_SYS", "OTHER"))
        refusal = Refusal.Exists(listOf("SONICADV_SYS"))
        twoWaySync()
        answer = CollectResult.NoSaves(listOf("OTHER"))
        refusal = null
        repeat(2) { twoWaySync() }
        assertEquals(2, restored.size)
    }

    /** Sigil says of such a card only that it has no save of the game. */
    @Test
    fun keepingACardWithASaveOfNoKnownGameIsNotForTheFirstSave() {
        card("MK-51000_vmu_save_A1.bin")
        answer = CollectResult.NoSaves(listOf("SONICADV_SYS"))
        twoWaySync()
        records.update { checkNotNull(Conflicts.answer(it, it.conflicts.values.single(), Choice.KEEP_DEVICE)) }
        twoWaySync()
        assertEquals(0, records.read().conflicts.size)
        card("MK-51000_vmu_save_A1.bin", "new game")
        answer = CollectResult.Collected("vmu_A1.bin", "new", SaveChange.CHANGED, byteArrayOf(1))
        twoWaySync()
        assertEquals(1 to 0, records.read().conflicts.size to saves.size)
    }

    private fun answered() =
        records.update {
            val answer = Answer(Choice.KEEP_DEVICE, emptyMap(), saved.id, saved.updatedAt)
            it.copy(
                answers = mapOf(ConflictKey(key) to answer),
                withoutSave = mapOf(key to "flycast_standalone"),
            )
        }

    /** As beta.2 left it, where the blank card was asked about. */
    @Test
    fun anAnswerThatKeptABlankCardIsNotForTheFirstSave() {
        answered()
        card("MK-51000_vmu_save_A1.bin", "new game")
        answer = CollectResult.Collected("vmu_A1.bin", "new", SaveChange.CHANGED, byteArrayOf(1))
        twoWaySync()
        assertEquals(1 to 0, records.read().conflicts.size to saves.size)
    }

    @Test
    fun anAnswerThatKeptABlankCardLetsTheSaveComeDown() {
        answered()
        theSaveComesDown()
    }
}
