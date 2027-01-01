package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SameSavesTest {
    private val watching = Settings(watched = setOf("a", "b"), sameSaves = SameSaves(all = true))
    private val question = ShareQuestion(mapOf("a" to ShareChoice("1", 1), "b" to ShareChoice("2", 2)))

    /** Two emulators have a save of each of these games. */
    private val both =
        SyncRecords(
            listOf("a", "b").flatMap { pkg -> listOf(GameKey(pkg, "/x"), GameKey(pkg, "/y")) }.associateWith {
                GameRecord(1)
            } + (GameKey("a", "/one") to GameRecord(2)),
        )

    @Test
    fun gamesWithDifferentSavesAreNotKeptTheSameInRomm() {
        val shares = ShareRecords(mapOf("/x" to SharedSave("1", 1)))
        val agreed = watching.agreedBy(shares, both).sameSaves
        assertEquals(listOf(true, false, true), listOf("/x", "/y", "/one").map(agreed::keeps))
        val asked = watching.agreedBy(shares.copy(questions = mapOf("/x" to question)), both).sameSaves
        assertEquals(false, asked.keeps("/x"))
    }

    @Test
    fun withoutSharedGamesTheSettingsStay() {
        val off = Settings()
        assertSame(off, off.agreedBy(ShareRecords(), both))
    }

    @Test
    fun aQuestionIsOpenUntilItIsAnsweredOrPointless() {
        val asked = ShareRecords(questions = mapOf("/x" to question))
        assertEquals(setOf("/x"), asked.openQuestions(watching).keys)
        assertEquals(
            emptySet(),
            asked.copy(answers = mapOf("/x" to ShareAnswer("a", "1"))).openQuestions(watching).keys,
        )
        assertEquals(emptySet(), asked.openQuestions(watching.copy(watched = setOf("a"))).keys)
        // A save of an emulator that is turned off now is no choice.
        val three =
            ShareRecords(
                questions =
                    mapOf(
                        "/x" to ShareQuestion(question.choices + ("off" to ShareChoice("9", 9))),
                    ),
            )
        assertEquals(mapOf("/x" to question), three.openQuestions(watching))
        assertEquals(emptySet(), asked.openQuestions(watching.copy(sameSaves = SameSaves())).keys)
    }
}
