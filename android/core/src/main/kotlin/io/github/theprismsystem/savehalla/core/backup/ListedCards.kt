package io.github.theprismsystem.savehalla.core.backup

/**
 * The memory cards in a [listing], for emulators that name them in a setting or have fixed names for them. Android's
 * shared storage [foldsCase]: it takes `Mcd001.ps2` and `mcd001.ps2` for one file, and so do the emulators. Sigil
 * would take the card under the other name for a missing one, and write a new one in its place.
 */
internal class ListedCards(
    private val listing: List<String>,
    private val foldsCase: Boolean,
) {
    /** What the card that a setting calls [name] is called in the card folder. A folder card has files below it. */
    private fun nameOf(name: String): String {
        val depth = name.count { it == '/' } + 2
        val there = listing.filter { it.startsWith("$FOLDER/") }.map { it.split('/').take(depth).joinToString("/") }
        val path = "$FOLDER/$name"
        val found = path.takeIf { it in there } ?: there.firstOrNull { it.equals(path, ignoreCase = true) }
        return found?.removePrefix("$FOLDER/") ?: name
    }

    /** [options] with the cards of [CARD_OPTIONS] as they are called in the folder. */
    fun named(options: Map<String, String>): Map<String, String> {
        if (!foldsCase) return options
        // Without a setting, sigil goes by the default name.
        val set = CARD_OPTIONS.mapValues { (option, default) -> options[option] ?: default }
        return options + set.mapValues { nameOf(it.value) }.filter { (option, name) -> name != set[option] }
    }

    /** [files] with each card that has a fixed name under that name. */
    fun withFixedNames(files: List<String>): List<String> =
        if (foldsCase) files.map { file -> fixedNameOf(file)?.takeIf { it !in files } ?: file } else files

    private fun fixedNameOf(file: String) = FIXED.firstOrNull { it.equals(file, ignoreCase = true) }

    companion object {
        private const val FOLDER = "memcards"

        /** PCSX2's settings for its two cards, and what it calls them without one (Pcsx2Config.cpp). */
        private val CARD_OPTIONS = mapOf("Slot1_Filename" to "Mcd001.ps2", "Slot2_Filename" to "Mcd002.ps2")

        /** The cards of ARMSX1, and DuckStation's shared ones. */
        private val FIXED =
            listOf(1, 2).flatMap { listOf("psxlab/cards/card$it.mcd", "$FOLDER/shared_card_$it.mcd") }

        /**
         * A path to ask the storage for, which is there only if it takes two spellings of one of the cards in [listing]
         * for one file. Null without a card to try it with.
         */
        fun otherSpelling(listing: List<String>): String? {
            val files = listing.toSet()
            return listing
                .filter { it.startsWith("$FOLDER/") || it.startsWith("psxlab/cards/") }
                .map { it.substringBeforeLast('/') + "/" + swapped(it.substringAfterLast('/')) }
                .firstOrNull { it !in files }
        }

        private fun swapped(name: String): String =
            name.map { if (it.isUpperCase()) it.lowercaseChar() else it.uppercaseChar() }.joinToString("")
    }
}
