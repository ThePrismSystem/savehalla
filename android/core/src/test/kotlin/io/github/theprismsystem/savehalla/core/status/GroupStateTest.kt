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
    fun aGroupShowsTheStateThatMostNeedsALook() {
        fun of(vararg kinds: RowKind) = GroupState.of(kinds.map { row(it.name, "DS", it) })
        assertEquals(RowKind.UPLOADED, of(RowKind.UPLOADED, RowKind.DOWNLOADED).kind)
        assertEquals(RowKind.UPLOADED, of(RowKind.UPLOADED, RowKind.NOT_IN_ROMM).kind)
        assertEquals(RowKind.NOT_IN_ROMM, of(RowKind.LEFT_OUT, RowKind.NOT_IN_ROMM).kind)
        val underWay = of(RowKind.NOT_IN_ROMM, RowKind.WAITING, RowKind.QUEUED, RowKind.UPLOADING)
        assertEquals(RowKind.WAITING to 3, underWay.kind to underWay.underWay)
        assertEquals(RowKind.ONLY_IN_ROMM, of(RowKind.ONLY_IN_ROMM).kind)
        assertEquals(RowKind.UPLOADED to 1, of(RowKind.ONLY_IN_ROMM, RowKind.UPLOADED).let { it.kind to it.onlyInRomm })
        // None of these is in RomM from this device.
        assertEquals(RowKind.NOT_IN_ROMM, of(RowKind.ONLY_IN_ROMM, RowKind.LEFT_OUT).kind)
        val asked = of(RowKind.FAILED, RowKind.WHICH_GAME)
        assertEquals(RowKind.CONFLICT to 2, asked.kind to asked.games)
        assertEquals(RowKind.FAILED, of(RowKind.WAITING, RowKind.FAILED).kind)
        assertEquals(
            GroupState(4, 1, 1, 1, synced = 1),
            of(*arrayOf(RowKind.UPLOADED, RowKind.FAILED, RowKind.QUEUED, RowKind.NOT_IN_ROMM)),
        )
    }
}
