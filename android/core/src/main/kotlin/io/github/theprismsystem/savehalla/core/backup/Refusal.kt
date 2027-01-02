package io.github.theprismsystem.savehalla.core.backup

/** Why sigil wouldn't collect or restore a save. */
sealed interface Refusal {
    /** What to note on the game. */
    val message: String

    /** The emulator keeps saves for each of [profiles], and the player hasn't said which are theirs. */
    data class PickProfile(
        val profiles: List<String>,
    ) : Refusal {
        init {
            require(profiles.size > 1) { "One profile needs no picking" }
        }

        override val message get() = "Pick which profile's saves to sync"
    }

    /** More than one file or folder could hold the save, and the emulator's settings don't say which. */
    data class AmbiguousFiles(
        val problem: String?,
    ) : Refusal {
        override val message get() =
            "SaveHalla can't tell which of these the emulator uses: ${problem.orEmpty().lines().joinToString(", ")}"
    }

    /** A shared card or volume changed since sigil last read it, so another game's saves go first. */
    data class Uncollected(
        val problem: String?,
    ) : Refusal {
        override val message get() = named("UNCOLLECTED", problem)
    }

    /**
     * Reading or writing failed. Some files of a restore may be written. [state] is then sigil's
     * note that the restore didn't finish.
     */
    class Io(
        val problem: String?,
        val state: ByteArray? = null,
    ) : Refusal {
        override val message get() = named("IO", problem)
    }

    /** A shared card has saves with the [names] of those to restore, and nothing tells that they are the game's. */
    data class Exists(
        val names: List<String>,
    ) : Refusal {
        override val message get() =
            "$IN_THE_WAY ${names.joinToString(", ")}$CLAIM_IT"

        companion object {
            private const val IN_THE_WAY = "The shared card already has"
            private const val CLAIM_IT = ". Tell SaveHalla which game it is from."

            /** Whether [error] is the [message] of a refusal that had [name] among its names. */
            fun isOver(
                error: String,
                name: String,
            ): Boolean =
                error.startsWith(IN_THE_WAY) &&
                    ", ${error.removePrefix("$IN_THE_WAY ").substringBeforeLast(CLAIM_IT)}, ".contains(", $name, ")
        }
    }

    /** Another client uploaded an Xbox save with signatures that no console has, to be made again for this one. */
    data object SignedElsewhere : Refusal {
        override val message get() =
            "Another app uploaded this Xbox save in a form that SaveHalla can't use. Restore an older save, or play " +
                "on with the save on this device."
    }

    /** The save to restore has saves of other games only. */
    data object OtherGames : Refusal {
        override val message get() =
            "The save to restore holds only saves of other games, so SaveHalla didn't use it. Restore an older " +
                "save, or play on with the save on this device."
    }

    /** The save to restore can't be opened, for [problem]. */
    data class Unopened(
        val problem: String?,
    ) : Refusal {
        override val message get() =
            "SaveHalla can't open the save to restore" + problem?.let { " ($it)" }.orEmpty() +
                ". Restore an older save, or play on with the save on this device."
    }

    /** SaveHalla wrote nothing, as [message] says. */
    data class Unsafe(
        override val message: String,
    ) : Refusal

    /** [code] is the name of any other of sigil's errors. */
    data class Other(
        val code: String,
        val problem: String?,
    ) : Refusal {
        override val message get() = named(code, problem)
    }

    companion object {
        /** The refusal for sigil's error [code], by name. */
        fun of(
            code: String,
            problem: String? = null,
            profiles: List<String> = emptyList(),
            state: ByteArray? = null,
        ): Refusal =
            when (code) {
                "AMBIGUOUS" -> if (profiles.size > 1) PickProfile(profiles) else AmbiguousFiles(problem)
                "UNCOLLECTED" -> Uncollected(problem)
                "IO" -> Io(problem, state)
                "EXISTS" -> Exists(problem.orEmpty().lines().filter { it.isNotEmpty() })
                "NEEDS_KEY" -> SignedElsewhere
                else -> Other(code, problem)
            }

        private fun named(
            code: String,
            problem: String?,
        ) = listOfNotNull(code, problem).joinToString(": ")
    }
}
