package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.games.Consoles

/** What the player narrows the Status list to. */
enum class StatusFilter { ALL, RECENT, NEEDS_ANSWER, NOT_BACKED_UP }

/**
 * A console with the [rows] under it. [state] also counts those shown above the consoles. [heading] is its
 * company when it's the first of it, empty for the first console of none that is known, and else null.
 */
data class ConsoleGroup(
    val name: String,
    val heading: String?,
    val state: GroupState,
    val rows: List<StatusRow>,
)

/** The Status list from top to bottom. Each part is empty while the filter or a search leaves it out. */
data class StatusList(
    val asking: List<StatusRow> = emptyList(),
    val failed: List<StatusRow> = emptyList(),
    val recent: List<StatusRow> = emptyList(),
    val consoles: List<ConsoleGroup> = emptyList(),
    /** The consoles are open at first, as there is one or the player looks for something. */
    val opensAll: Boolean = false,
) {
    val rows: List<StatusRow> get() = asking + failed + recent + consoles.flatMap { it.rows }

    val isEmpty: Boolean get() = asking.isEmpty() && failed.isEmpty() && recent.isEmpty() && consoles.isEmpty()

    companion object {
        /** How many games [StatusFilter.RECENT] shows. */
        const val RECENT = 20

        /** The game with [key], the one that took its place, or the one to show first. */
        fun focused(
            key: String?,
            needs: List<StatusRow>,
            games: List<StatusRow>,
        ): StatusRow? {
            val rows = needs + games
            return rows.firstOrNull { it.key == key }
                ?: key?.let { gone -> rows.firstOrNull { it.replaces(gone) } }
                ?: firstChoice(needs, games)
        }

        /** The game to show first: one that needs the player, or else the one that synced last. */
        fun firstChoice(
            needs: List<StatusRow>,
            games: List<StatusRow>,
        ): StatusRow? =
            needs.firstOrNull() ?: games.firstOrNull { it.kind == RowKind.FAILED }
                ?: games.maxByOrNull { it.atMs ?: Long.MIN_VALUE }

        /** The questions in [needs] and the other [games], those with [query] in their title. */
        fun of(
            needs: List<StatusRow>,
            games: List<StatusRow>,
            filter: StatusFilter,
            query: String,
        ): StatusList {
            val words = query.trim()
            val found = { rows: List<StatusRow> -> rows.filter { it.title.contains(words, ignoreCase = true) } }
            val asking = found(needs)
            val all = found(games)
            val failed = all.filter { it.kind == RowKind.FAILED }
            return when (filter) {
                StatusFilter.ALL -> {
                    val consoles = consoles(all - failed.toSet(), asking + all)
                    StatusList(
                        asking,
                        failed,
                        consoles = consoles,
                        opensAll = words.isNotEmpty() || consoles.size == 1,
                    )
                }
                StatusFilter.RECENT -> StatusList(asking, failed, recent = recent(all))
                StatusFilter.NEEDS_ANSWER -> StatusList(asking)
                StatusFilter.NOT_BACKED_UP -> {
                    val left = all.filter { it.kind.notBackedUp }
                    StatusList(consoles = consoles(left, left), opensAll = true)
                }
            }
        }

        private fun recent(rows: List<StatusRow>): List<StatusRow> =
            rows
                .filter { it.kind != RowKind.FAILED && !it.kind.notBackedUp }
                .filter { it.atMs != null || it.kind == RowKind.UPLOADING }
                .sortedWith(
                    compareBy<StatusRow> {
                        it.kind != RowKind.UPLOADING
                    }.thenByDescending { it.atMs ?: Long.MIN_VALUE },
                ).take(RECENT)

        /**
         * [counted] by console, with those that are also in [rows] under it. A console with all its games above
         * the consoles is left out.
         */
        private fun consoles(
            rows: List<StatusRow>,
            counted: List<StatusRow>,
        ): List<ConsoleGroup> {
            val under = rows.groupBy { it.console }
            val groups = counted.groupBy { it.console }.filterKeys { it in under }.toSortedMap(Consoles.ORDER)
            var company: String? = null
            return groups.map { (name, all) ->
                val own = Consoles.companyOf(name)
                val heading = own.takeIf { it != company }
                company = own
                ConsoleGroup(name, heading, GroupState.of(all), under[name].orEmpty())
            }
        }
    }
}
