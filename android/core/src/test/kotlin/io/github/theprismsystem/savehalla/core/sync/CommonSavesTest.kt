package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.romm.RommSave
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What RomM's save of the second disc is next to the save that the first disc left. */
class CommonSavesTest {
    private val first = gshe
    private val second =
        gshe.copy(
            game = gshe.game.copy(path = "/g/disc2.iso"),
            romId = 2,
            contentPath = "/g/disc2.iso",
        )
    private val files = setOf("save.gci")
    private val newest = save(1, "hour 40", 40)
    private val line = listOf(save(1, "hour 2", 2), newest)

    private fun save(
        romId: Int,
        hash: String?,
        minute: Int,
    ) = RommSave(minute, "s", "autosave", at(minute), hash, romId, "dolphin_standalone", null)

    private fun at(minute: Int) = "2026-12-01T10:%02d:00".format(minute)

    private fun record(
        target: GameTarget,
        hash: String?,
        at: String?,
        slot: String = "autosave",
    ) = target.game.path to GameRecord(target.romId, contentHash = hash, slot = slot, syncedSaveAt = at)

    private fun common(saves: List<RommSave>) =
        CommonSaves(listOf(first, second, gale), RemoteView.of(saves, emptyList(), "dolphin_standalone", setOf(null)))

    private fun weigh(
        theirs: RommSave,
        vararg records: Pair<String, GameRecord>,
        saves: List<RommSave> = line,
        filesOf: (GameTarget) -> Set<String> = { files },
    ) = common(saves + theirs).weigh(second, theirs, mapOf(*records), filesOf)

    private val firsts = record(first, "hour 40", at(40))

    @Test
    fun anOlderSaveOfTheOtherGameIsKnownByItsHash() {
        assertEquals(Weighed.OLDER, weigh(save(2, "hour 2", 3), firsts))
        assertEquals(Weighed.OLDER, weigh(save(2, "hour 2", 3), firsts, record(second, "hour 2", at(3))))
        assertEquals(Weighed.UNSURE, weigh(save(2, "never seen", 3), firsts))
        assertEquals(Weighed.UNSURE, weigh(save(2, null, 3), firsts))
        // It came back after the other game's newest.
        assertEquals(Weighed.UNSURE, weigh(save(2, "hour 2", 41), firsts))
        assertEquals(Weighed.UNSURE, weigh(save(2, "hour 2", 3), record(first, "hour 40", null)))
    }

    @Test
    fun theSameSaveIsFine() {
        assertEquals(Weighed.FINE, weigh(save(2, "hour 40", 41), firsts))
        val both = line + save(1, "hour 50", 50)
        assertEquals(Weighed.FINE, weigh(save(2, "hour 50", 51), firsts, saves = both))
    }

    @Test
    fun aSaveThatTheOtherGameHasNoNewerOneOfIsFine() {
        val theirs = save(2, "hour 41", 41)
        assertEquals(Weighed.FINE, weigh(theirs))
        assertEquals(Weighed.FINE, weigh(theirs, firsts, record(second, "hour 40", at(40))))
        assertEquals(Weighed.FINE, weigh(theirs, record(first, "hour 2", at(2)), record(second, "hour 40", at(40))))
        assertEquals(Weighed.FINE, weigh(theirs, record(first, null, at(40))))
        assertEquals(Weighed.FINE, weigh(theirs, record(first, "hour 40", at(40), slot = "Thor")))
        assertEquals(Weighed.FINE, weigh(theirs, firsts) { if (it == first) files else emptySet() })
        assertEquals(Weighed.FINE, weigh(theirs, firsts) { setOf(it.game.path) })
    }

    @Test
    fun onlyAnotherGameInRommWithTheIdIsANamesake() {
        assertEquals(listOf(second), common(line).namesakes(first))
        assertEquals(emptyList(), common(line).namesakes(gale))
        assertFalse(first.copy(game = first.game.copy(platform = "wii")).isNamesakeOf(second))
        assertFalse(first.copy(romId = 2).isNamesakeOf(second))
    }

    @Test
    fun anOldSaveOfTheOtherGameIsKnownBeforeEitherIsHere() {
        val old = save(2, "hour 2", 3)
        assertTrue(common(line + old).isOldOfAnother(second, old) { emptySet() })
        assertFalse(common(line + old).isOldOfAnother(first, newest) { emptySet() })
        listOf(save(2, "hour 40", 3), save(2, null, 3), save(2, "never seen", 3), save(2, "hour 2", 41)).forEach {
            assertFalse(common(line + it).isOldOfAnother(second, it) { emptySet() })
        }
        assertFalse(common(line + old).isOldOfAnother(second, old) { setOf(it.game.path) })
        assertFalse(common(listOf(old)).isOldOfAnother(second, old) { emptySet() })
    }
}
