package io.github.theprismsystem.savehalla.core.status

import kotlin.test.Test
import kotlin.test.assertEquals

class GroupStateTest {
    private fun row(
        title: String,
        console: String,
        kind: RowKind = RowKind.UPLOADED,
    ) = StatusRow("/g/$title", "pkg", title, "Emulator", kind, 5, null, console = console)

    @Test
    fun consolesFollowTheirNewestSave() {
        val rows = listOf(row("a", "DS"), row("b", "Switch"), row("c", "DS"))
        assertEquals(
            listOf("DS" to listOf("a", "c"), "Switch" to listOf("b")),
            rows.byConsole().map { (name, games) -> name to games.map { it.title } },
        )
    }

    @Test
    fun failedSavesComeFirstInTheirConsoleAndWithIt() {
        val rows = listOf(row("a", "DS"), row("b", "Switch"), row("c", "Switch", RowKind.FAILED))
        assertEquals(
            listOf("Switch" to listOf("c", "b"), "DS" to listOf("a")),
            rows.byConsole().map { (name, games) -> name to games.map { it.title } },
        )
    }

    @Test
    fun aGroupShowsTheStateThatMostNeedsALook() {
        fun of(vararg kinds: RowKind) = GroupState.of(kinds.map { row(it.name, "DS", it) })
        assertEquals(RowKind.UPLOADED, of(RowKind.UPLOADED, RowKind.DOWNLOADED).kind)
        assertEquals(RowKind.NOT_IN_ROMM, of(RowKind.UPLOADED, RowKind.NOT_IN_ROMM).kind)
        val underWay = of(RowKind.NOT_IN_ROMM, RowKind.WAITING, RowKind.QUEUED, RowKind.UPLOADING)
        assertEquals(RowKind.WAITING to 3, underWay.kind to underWay.underWay)
        val asked = GroupState.of(listOf(row("a", "DS", RowKind.FAILED)), asking = 1)
        assertEquals(RowKind.CONFLICT to 2, asked.kind to asked.saves)
        assertEquals(RowKind.FAILED, of(RowKind.WAITING, RowKind.FAILED).kind)
        assertEquals(
            GroupState(4, 1, 1, 1),
            of(*arrayOf(RowKind.UPLOADED, RowKind.FAILED, RowKind.QUEUED, RowKind.NOT_IN_ROMM)),
        )
    }
}
