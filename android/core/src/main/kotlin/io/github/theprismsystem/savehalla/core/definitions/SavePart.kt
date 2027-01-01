package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlinx.serialization.Serializable

/**
 * Saves of an app that are in a place and a [layout] of their own, such as those of one console, or of one game that
 * has an engine for itself. They sync apart from the app's other saves, once the app has made the [root].
 */
@Serializable
data class SavePart(
    val platform: String,
    val layout: String,
    /** The folder that has the saves, a [PathTemplate] in which `{root}` is the app's save root. */
    val root: String,
    /** The setting with the folder that the player chose in place of [root]. The app passes over one that is gone. */
    val rootFrom: Setting? = null,
    /** The files of each game, for a [layout] of SaveHalla's own. */
    val packed: PackedSaves? = null,
    /** Folders below [root] that the app has in another place, as [PathTemplate]s. */
    val folders: Map<String, String> = emptyMap(),
    /** What sigil has to know of the emulator. The app gives the player no choice in it. */
    val options: Map<String, String> = emptyMap(),
) {
    init {
        folders.keys.forEach { requireBelowRoot(it) }
    }

    fun has(game: LocalGame): Boolean =
        game.platform == platform &&
            (packed == null || packed.games.isEmpty() || game.identity?.let(packed::isFor) == true)
}
