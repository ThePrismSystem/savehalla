package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.definitions.FileSaves
import io.github.theprismsystem.savehalla.core.definitions.PrefsXml
import io.github.theprismsystem.savehalla.core.definitions.SaveSearch
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.entriesIn
import io.github.theprismsystem.savehalla.core.sync.offMissingCard

/** Finds the save of each game as an app with a [search] does. [app] is the app's own folder. */
internal class SearchedFolders(
    private val access: SaveRootAccess,
    private val saves: FileSaves,
    private val search: SaveSearch,
    private val prefs: PrefsXml,
    app: String,
) {
    private val chosen = prefs.text(search.chosenKey)?.trimEnd('/')
    private val forAll =
        listOf(chosen ?: app) +
            prefs
                .value(search.moreKey)
                .orEmpty()
                .lines()
                .map { it.trim().trimEnd('/') }
                .filter { it.isNotEmpty() }
    private val files = HashMap<String, Set<String>>()

    /**
     * The folder of [game]'s save and its layout. The app has a core for its platform. Null when the save can be on
     * an SD card that isn't in, as one in a later folder is then not the one in use.
     */
    suspend fun placeOf(game: LocalGame): Pair<String, String>? {
        val core = saves.cores.getValue(game.platform.orEmpty())
        val own = prefs.text(search.ownKey + game.path.substringAfterLast('/'))?.trimEnd('/')
        val beside = game.path.substringBeforeLast('/').takeIf { game.platform in search.besideFirst }
        val folders = own?.let(::listOf) ?: (listOfNotNull(beside) + forAll)
        val missing = access.offMissingCard(folders)
        val places =
            folders.takeWhile { it != missing }.flatMap { folder ->
                listOfNotNull(core.layout, core.orElse).map {
                    folder to
                        it
                }
            }
        return places.firstOrNull { (folder, layout) -> stemOf(game) + endingOf(layout) in filesIn(folder) }
            ?: ((own ?: chosen ?: folders.first()) to core.layout).takeIf { missing == null }
    }

    private suspend fun filesIn(folder: String): Set<String> =
        files.getOrPut(folder) {
            access
                .entriesIn(folder)
                .map { it.path }
                .toSet()
        }
}
