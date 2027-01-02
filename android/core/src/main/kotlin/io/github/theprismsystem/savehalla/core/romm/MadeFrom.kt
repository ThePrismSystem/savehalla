package io.github.theprismsystem.savehalla.core.romm

/**
 * RomM's [id] for the save that an upload was made from: the one the device had in common with RomM when the player
 * went on, or the one that the player kept the device's over. The upload carries it as a label, `Made from save 123`,
 * which RomM's own pages show too. By following these, another device knows whether a save continues its own.
 *
 * RomM can answer an upload with a save it had already, for the same content. IDs only go up, so a save no later than
 * [newest], the highest ID before the upload, is no new one and gets no label.
 */
data class MadeFrom(
    val id: Int,
    val newest: Int,
) {
    val label: String get() = "Made from save $id"

    companion object {
        private val LABEL = Regex("""Made from save (\d+)""")

        fun isLabel(label: String): Boolean = LABEL.matches(label)

        /** The ID that [labels] tell, some of which the player can have written. */
        fun from(labels: List<String>): Int? =
            labels.firstNotNullOfOrNull {
                LABEL
                    .matchEntire(it)
                    ?.groupValues
                    ?.get(1)
                    ?.toIntOrNull()
            }
    }
}
