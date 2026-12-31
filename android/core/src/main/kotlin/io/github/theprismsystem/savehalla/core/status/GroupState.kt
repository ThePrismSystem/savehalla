package io.github.theprismsystem.savehalla.core.status

/** How the saves of one console stand, for the line that shows while its games are hidden. */
data class GroupState(
    val saves: Int,
    val failed: Int = 0,
    /** Uploading now, or waiting to. */
    val underWay: Int = 0,
    val notInRomm: Int = 0,
    /** Waiting for the player, in the list above the groups. */
    val asking: Int = 0,
) {
    /** What the group's own two slots show: the state of its saves that most needs a look. */
    val kind: RowKind
        get() =
            when {
                asking > 0 -> RowKind.CONFLICT
                failed > 0 -> RowKind.FAILED
                underWay > 0 -> RowKind.WAITING
                notInRomm > 0 -> RowKind.NOT_IN_ROMM
                else -> RowKind.UPLOADED
            }

    companion object {
        /** For the [rows] of a console, of which [asking] more wait for an answer. */
        fun of(
            rows: List<StatusRow>,
            asking: Int = 0,
        ) = GroupState(
            rows.size + asking,
            rows.count { it.kind == RowKind.FAILED },
            rows.count { it.kind == RowKind.UPLOADING || it.kind == RowKind.WAITING || it.kind == RowKind.QUEUED },
            rows.count { it.kind == RowKind.NOT_IN_ROMM },
            asking,
        )
    }
}

/**
 * These rows by console. Failed saves come first in their console, and consoles with one come before the others.
 * The rest keeps the order of the rows, which have the newest first.
 */
fun List<StatusRow>.byConsole(): List<Pair<String, List<StatusRow>>> =
    sortedByDescending { it.kind == RowKind.FAILED }.groupBy { it.console }.toList()
