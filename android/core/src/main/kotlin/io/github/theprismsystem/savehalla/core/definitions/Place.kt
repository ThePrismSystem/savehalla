package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.serialization.Serializable

/**
 * Where a file or folder that sigil expects at [at], below the save root, really is. A setting can name it: the
 * first of [from] that does wins. Or the emulator has a folder order of its own, which [path] gives, and then both
 * are [GamePath]s.
 */
@Serializable
data class Place(
    val at: String,
    val from: List<SaveRootSource> = emptyList(),
    val path: String? = null,
    /** A relative value in a setting is below this folder of the save root, `""` being the root itself. */
    val relativeTo: String? = null,
    /** The emulator keeps its default folder while the one named isn't there. */
    val onlyIfThere: Boolean = false,
    /**
     * The folder named is a second one. Each folder this many levels below it that the first one doesn't have is
     * read from there, as XenDroid does with its content root.
     */
    val depth: Int? = null,
    /**
     * A folder beside those of a second folder, with something in it for each of them under the same name, which goes
     * with that one. XenDroid has the headers of saves so.
     */
    val beside: String? = null,
) {
    init {
        require(from.isEmpty() != (path == null)) { "The place $at needs either a setting or a path" }
        require(
            depth == null || (!onlyIfThere && relativeTo == null),
        ) { "A second folder for $at is always used as it is" }
        requireBelowRoot(at, relativeTo.orEmpty())
        require((path == null) == (GamePath(at).fixed == at)) { "Only a path of its own can depend on the game: $at" }
    }

    /**
     * What [path] has of the game that plays from [real], put into [at]. Null when no game does, and for extra data
     * with the ID of another game, as sigil would take it for that one's.
     */
    fun placeOf(
        path: GamePath,
        real: String,
    ): String? =
        path.match(real)?.let { found ->
            val parts = partsOf(found[GamePart.TITLE_ID].orEmpty())
            val extra = found[GamePart.EXTDATA_ID]
            if (extra == null || extra == parts[GamePart.EXTDATA_ID]) GamePath(at).of(parts + found) else null
        }
}

/** Where a game with [titleId] has its saves by these places, below the save root to the real path. */
fun List<Place>.ofGame(
    titleId: String,
    resolve: (String) -> String,
): Map<String, String> {
    val parts = partsOf(titleId)
    return mapNotNull { place ->
        place.path?.let { GamePath(resolve(it)).of(parts) }?.let { real ->
            GamePath(place.at).of(parts)?.let { it to real }
        }
    }.toMap()
}
