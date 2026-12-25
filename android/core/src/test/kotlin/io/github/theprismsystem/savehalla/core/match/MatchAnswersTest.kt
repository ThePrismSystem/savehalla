package io.github.theprismsystem.savehalla.core.match

import kotlin.test.Test
import kotlin.test.assertEquals

class MatchAnswersTest {
    @Test
    fun answerReplacesAnEarlierOne() {
        val answers = MatchAnswers(mapOf("/g/a.iso" to 1, "/g/b.iso" to 2))
        assertEquals(MatchAnswers(mapOf("/g/a.iso" to null, "/g/b.iso" to 2)), answers.with("/g/a.iso", null))
    }

    @Test
    fun fileChosenForARomTakesItFromTheOthers() {
        val answers = MatchAnswers(mapOf("/g/a.iso" to 1, "/g/b.iso" to 2, "/g/c.iso" to null))
        assertEquals(
            MatchAnswers(mapOf("/g/b.iso" to 2, "/g/c.iso" to null, "/g/d.iso" to 1)),
            answers.insteadOfOthers("/g/d.iso", 1),
        )
    }
}
