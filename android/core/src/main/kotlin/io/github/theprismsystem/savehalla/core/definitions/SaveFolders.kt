package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.Serializable

/**
 * Saves that aren't where the layout has them: [places] say where they are. [perGame] is for layouts that keep them in
 * `saves/<title id>` with the device save in `saves/<title id>_device`, as the peanuts layout does, and names a game's
 * own folder, used as it is.
 */
@Serializable
data class SaveFolders(
    val places: List<Place> = emptyList(),
    val perGame: PerGameFolders? = null,
    /** Saves can also be in Eden's newer folders. */
    val edenNewer: Boolean = false,
    /** Folders whose files go before those of the same name in the save root. */
    val firstLooks: List<FirstLook> = emptyList(),
    val homes: GameHomes? = null,
) {
    /**
     * Where the settings moved each of [places], by its folder below the save [root]. [read] gives a settings file's
     * text by its [PathTemplate], and [isThere] tells whether a folder exists. A place that is relative to another
     * folder sees where that one went.
     */
    suspend fun moved(
        root: String,
        isThere: suspend (String) -> Boolean = { true },
        read: suspend (String) -> String?,
    ): Map<String, String> {
        val resolved = linkedMapOf<String, String>()
        for (place in places.filter { it.depth == null }) {
            val base = place.relativeTo?.let { resolved[it] ?: if (it.isEmpty()) root else "$root/$it" }
            // The emulator looks for the folder that the player chose, and makes the one below it when it first saves.
            val chosen = if (place.onlyIfThere) named(place, base, read, isWhole = false) else null
            if (chosen == null || isThere(chosen)) named(place, base, read)?.let { resolved[place.at] = it }
        }
        return resolved
    }

    /** The second folders that the settings name, each with its place. */
    suspend fun seconds(read: suspend (String) -> String?): List<Pair<Place, String>> =
        places.filter { it.depth != null }.mapNotNull { place -> named(place, null, read)?.let { place to it } }

    private suspend fun named(
        place: Place,
        base: String?,
        read: suspend (String) -> String?,
        isWhole: Boolean = true,
    ): String? =
        place.from
            .firstNotNullOfOrNull { source ->
                val used = if (isWhole) source else source.copy(subfolder = null)
                read(source.file)?.let { used.rootFrom(it, base) }
            }?.trimEnd('/')

    companion object {
        /** The folder with a folder for each game. A setting can move all of it. */
        const val SAVES = "saves"
        private const val DEVICE = "_device"

        /** Each game's own folder, unless it is the [global] folder itself. */
        fun ofGames(
            global: String?,
            perGame: Map<String, String>,
        ): Map<String, String> =
            perGame
                .filterValues { it != global }
                .flatMap { (id, folder) -> listOf("$SAVES/$id" to folder, "$SAVES/$id$DEVICE" to "$folder$DEVICE") }
                .toMap()

        /**
         * The games that play the save in the app's own `saves` folder though a global folder is
         * set, back at [root]. For these, the app's folder holds a save, the global one holds none,
         * and the game never played from there ([lives]). [app] and [global] list the two folders
         * (Peanuts' SavesFolder.pick).
         */
        fun keptInApp(
            root: String,
            app: Walked?,
            global: Walked?,
            lives: Set<String>,
        ): Map<String, String> =
            (titlesIn(app) - titlesIn(global) - lives)
                .flatMap { id -> listOf("$SAVES/$id", "$SAVES/$id$DEVICE") }
                .associateWith { "$root/$it" }

        /** The title IDs with a file in their save folder, their device save or another user's. */
        private fun titlesIn(folder: Walked?): Set<String> =
            folder
                ?.entries
                .orEmpty()
                .filter { !it.isDirectory && '/' in it.path }
                .map { it.path.substringBefore('/').take(TITLE_ID) }
                .toSet()

        private const val TITLE_ID = 16
    }
}

/**
 * The folders that [setting] names, where the emulator looks for a file named like [files] before it looks in the save
 * root. A file that none of them has goes in the save root, as the emulator finds it there.
 */
@Serializable
data class FirstLook(
    val setting: Setting,
    val files: String,
) {
    init {
        Regex(files)
    }
}

/**
 * A prefs-xml file ([file] is a [PathTemplate]) whose strings named `<keyPrefix><title id>` each name
 * a game's folder. Other settings can start with the prefix too. With [keepsInApp], a game can stay in the app's own
 * folder after the player chose one for all games, as in Peanuts.
 */
@Serializable
data class PerGameFolders(
    val file: String,
    val keyPrefix: String,
    val keepsInApp: Boolean = false,
) {
    /** Title ID to folder, from the file's [text]. */
    fun read(text: String): Map<String, String> =
        PrefsXml(text)
            .withPrefix(keyPrefix)
            .filterKeys(TITLE_ID::matches)
            .mapNotNull { (id, value) ->
                DocumentTree
                    .settingPath(value.trim())
                    ?.trimEnd('/')
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { id to it }
            }.toMap()

    private companion object {
        val TITLE_ID = Regex("[0-9A-Fa-f]+")
    }
}
