package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.UnreadableCard

/**
 * The memory cards a run read, each once. A card that won't read until it changes, such as a
 * damaged one, counts as holding no games. It goes in [unreadable], by its path below the root,
 * with sigil's reason. Each is read where it really is, since [redirects] can move a card or its
 * folder out of the root.
 */
internal class CardReads(
    private val collector: SaveCollector,
    private val layout: String,
    private val root: String,
    private val redirects: Redirects,
) {
    private val read = HashMap<String, List<String>>()
    val unreadable = sortedMapOf<String, String>()

    fun ids(path: String): List<String> =
        read.getOrPut(path) {
            try {
                collector.cardIds(layout, root, redirects.real(root, path))
            } catch (e: UnreadableCard) {
                unreadable[path] = e.reason
                emptyList()
            }
        }

    /** Reads every card again, for a plan made from a fresh walk. */
    fun forget() {
        read.clear()
        unreadable.clear()
    }
}
