package io.github.theprismsystem.savehalla.core.status

/**
 * How the saves of the games of one console stand, for the line that opens and closes them. A game with a save
 * in two emulators counts once.
 */
data class GroupState(
    val games: Int,
    val failed: Int = 0,
    /** Uploading now, or waiting to. */
    val underWay: Int = 0,
    val notBackedUp: Int = 0,
    /** Waiting for the player, in the list above the consoles. */
    val asking: Int = 0,
    /** With a save in RomM and none on this device. */
    val onlyInRomm: Int = 0,
    /** With the latest save here in RomM. */
    val synced: Int = 0,
) {
    /** What the console's own marks show: the state of its saves that most needs a look. */
    val kind: RowKind
        get() =
            when {
                asking > 0 -> RowKind.CONFLICT
                failed > 0 -> RowKind.FAILED
                underWay > 0 -> RowKind.WAITING
                // Once one is in RomM, the others say on their own rows why they are not.
                synced > 0 -> RowKind.UPLOADED
                notBackedUp > 0 -> RowKind.NOT_IN_ROMM
                else -> RowKind.ONLY_IN_ROMM
            }

    companion object {
        /** For all the [rows] of a console, those shown above the consoles included. */
        fun of(rows: List<StatusRow>) =
            GroupState(
                rows.distinctBy { it.path }.size,
                rows.count { it.kind == RowKind.FAILED },
                rows.count { it.kind == RowKind.UPLOADING || it.kind == RowKind.WAITING || it.kind == RowKind.QUEUED },
                rows.filter { it.kind.notBackedUp }.distinctBy { it.path }.size,
                rows.count { it.kind.asks },
                rows.filter { it.kind == RowKind.ONLY_IN_ROMM }.distinctBy { it.path }.size,
                rows
                    .filter { it.kind == RowKind.UPLOADED || it.kind == RowKind.DOWNLOADED }
                    .distinctBy { it.path }
                    .size,
            )
    }
}
