package io.github.theprismsystem.savehalla.core.setup

import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FirstSyncTest {
    private fun question(path: String) = StatusRow(path, "org.a", path, "A", RowKind.WHICH_GAME, null, null)

    @Test
    fun eachQuestionIsAskedOnce() {
        val sync = FirstSync(finished = true, questions = listOf(question("/a"), question("/b")))
        val first = sync.nextAfter(emptySet())
        assertEquals("/a", first?.path)
        val second = sync.nextAfter(setOf(first!!.key))
        assertEquals("/b", second?.path)
        assertNull(sync.nextAfter(setOf(first.key, second!!.key)))
    }
}
