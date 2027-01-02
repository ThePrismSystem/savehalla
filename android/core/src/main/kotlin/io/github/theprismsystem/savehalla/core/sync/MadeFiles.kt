package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.FOLDER_SAVES
import io.github.theprismsystem.savehalla.core.backup.isOfOtherMaker
import java.util.concurrent.ConcurrentHashMap

/**
 * The files that restores wrote since the look at the save root that a run goes by. Sigil takes a card that isn't
 * listed for a missing one, and makes a blank one in its place. So a card that one game's restore made has to be listed
 * for the next game.
 */
internal class MadeFiles {
    /** The full path of each as the layout has it, with the one it is reached by. */
    private val made = ConcurrentHashMap<String, String>()

    /** Notes the files [written] by a restore, of which some can be gone. */
    suspend fun note(
        written: Map<String, String>,
        access: SaveRootAccess,
    ) = written.forEach { (at, path) -> if (access.exists(path)) made[at] = path else made -= at }

    /** [request], with the files listed that are its game's place too, which [pathOf] tells. */
    fun listedIn(
        request: CollectRequest,
        pathOf: (at: String) -> String,
    ): CollectRequest {
        // Saves that are folders of their own can't be another game's.
        if (request.game.platform in FOLDER_SAVES) return request
        val root = "${request.saveRoot}/"
        val here =
            made.filter { (at, path) ->
                at.startsWith(root) &&
                    !request.game.isOfOtherMaker(at) &&
                    pathOf(at) == path
            }
        val new = here.keys.map { it.removePrefix(root) }.sorted() - request.listing.toSet()
        return if (new.isEmpty()) request else request.copy(listing = request.listing + new)
    }
}
