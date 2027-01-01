package io.github.theprismsystem.savehalla.core.backup

import java.io.File

/** The memory cards in Flycast's save folder, such as `<game ID>_vmu_save_A1.bin`. */
internal object FlycastCards {
    private const val OWN = "_vmu_save_"
    private val CARD = Regex("""([^/]+_)?vmu_save_[A-D][12]\.bin""")

    /** Whether the file at [path], below the save root, is one of them. */
    fun isCard(path: String): Boolean = CARD.matches(path)

    /**
     * Whether the file at [path] is a card that Flycast gives [target]: its own, named after its ID or, from older
     * versions, after its file, or one for every game.
     */
    fun isOf(
        target: GameTarget,
        path: String,
    ): Boolean {
        if (target.game.platform != "dreamcast" || !isCard(path)) return false
        val owner = path.substringBeforeLast(OWN, "")
        return owner.isEmpty() ||
            owner == File(target.contentPath).name ||
            idsOf(target).any { it.replace(SaveLocator.NOT_IN_NAMES, "_") == owner }
    }
}
