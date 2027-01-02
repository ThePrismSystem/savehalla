package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.folders
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.library.ScummVmIni
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * What an emulator's own files say about its games: the game folders its settings name, and the
 * games installed in it. These are read while the emulator syncs, as only then are its save root
 * and the helper at hand.
 */
class EmulatorFolders(
    private val stores: SyncStores,
    private val scanner: LibraryScanner,
) {
    /** Returns what to tell the player when the settings can't be read. */
    suspend fun note(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        access: SaveRootAccess,
    ): String? {
        val unread = noteFolders(definition, pkg, root, access)
        definition.gameList?.let { noteListed(definition, PathTemplate.resolve(it, pkg), pkg, access) }
        if (definition.ownGames.isNotEmpty()) noteOwn(definition, pkg, root, access)
        if (definition.installedGames.isNotEmpty()) {
            val tmp = Files.createTempDirectory("installed").toFile()
            try {
                Visit(definition, pkg, access, tmp).noteInstalled(root)
            } finally {
                tmp.deleteRecursively()
            }
        }
        return unread?.let {
            "SaveHalla can't read $it, where ${definition.name} has its game folders. " +
                "If games are missing, add their folders in SaveHalla."
        }
    }

    /**
     * Keeps the games that the emulator itself lists in [file]. Without the file, it has none. Of more than one in a
     * folder, the one from before stays, as its records and its game in RomM are kept by the folder.
     */
    private suspend fun noteListed(
        definition: EmulatorDefinition,
        file: String,
        pkg: String,
        access: SaveRootAccess,
    ) {
        val platform = definition.platforms.first()
        val listed = access.readSettings(file)?.let(ScummVmIni::games).orEmpty()
        stores.library.update { index ->
            val (own, others) = index.games.partition { it.installedBy == pkg }
            val before = own.associate { it.path to it.titleId }
            val games =
                listed.groupBy({ it.second }, { it.first }).map { (folder, names) ->
                    val name = before[folder]?.takeIf { it in names } ?: names.first()
                    val game = GameIdentity(platform, name, name, name, 0)
                    LocalGame(folder, 0, 0, platform, game, null, true, pkg, scanner.version)
                }
            index.copy(games = others + games)
        }
    }

    /** Keeps the game files in the app's own folders. Their names are all that the saves need. */
    private suspend fun noteOwn(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        access: SaveRootAccess,
    ) {
        val cores = definition.fileSaves?.cores.orEmpty()
        val platforms =
            definition.extensions
                .filterKeys { it in cores }
                .flatMap { (platform, endings) -> endings.map { it to platform } }
                .toMap()
        val walks = definition.ownGames.map { it to access.walk("$root/$it", 1) }
        val found =
            walks.flatMap { (folder, walked) ->
                walked?.entries.orEmpty().filter { !it.isDirectory }.mapNotNull { file ->
                    platforms[file.path.substringAfterLast('.', "").lowercase()]?.let { platform ->
                        LocalGame(
                            "$root/$folder/${file.path}",
                            file.size,
                            file.mtimeMs,
                            platform,
                            null,
                            null,
                            installedBy = pkg,
                            identifiedBy = scanner.version,
                        )
                    }
                }
            }
        stores.library.update { index ->
            val (own, others) = index.games.partition { it.installedBy == pkg }
            val before = own.associateBy { it.path }
            // Games that a listing which stopped short leaves out may still be there.
            val unseen =
                own.filter { game ->
                    walks.any { it.second?.truncated == true } &&
                        found.none { it.path == game.path }
                }
            val games =
                found.map { game ->
                    val known = before[game.path]
                    when {
                        known == null -> game
                        known.size == game.size && known.mtimeMs == game.mtimeMs -> known
                        else -> game.copy(savedIn = known.savedIn, onlyInRomm = known.onlyInRomm)
                    }
                }
            index.copy(games = (others + games + unseen).sortedBy { it.path })
        }
    }

    /**
     * Keeps the folders the emulator's settings name. The next refresh scans the new ones, and everything
     * when one is gone. While a settings file can't be read, the folders from before stay, and its path is returned.
     */
    private suspend fun noteFolders(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        access: SaveRootAccess,
    ): String? {
        val before =
            stores.settings
                .read()
                .emulatorFolders[pkg]
                .orEmpty()
        var unread: String? = null
        val named =
            definition.gameFolders.flatMap { source ->
                val file = PathTemplate.resolve(source.file, pkg, root = root)
                try {
                    access
                        .readSettings(file)
                        ?.let(source::folders)
                        .orEmpty()
                } catch (e: HelperUnavailable) {
                    throw e
                } catch (_: IOException) {
                    unread = file
                    emptyList()
                }
            }
        val folders = (if (unread != null) before + named else named).distinct()
        if (folders != before) {
            var gone = false
            stores.settings.update { old ->
                old.copy(emulatorFolders = old.emulatorFolders + (pkg to folders)).also { now ->
                    val named = (now.gameFolders + now.emulatorFolders.values.flatten()).map { it.trimEnd('/') }
                    gone = old.scanFolders().any { it !in named }
                }
            }
            if (gone) stores.times.update { it.rescan() }
        }
        return unread
    }

    private inner class Visit(
        val definition: EmulatorDefinition,
        val pkg: String,
        val access: SaveRootAccess,
        val tmp: File,
    ) {
        /** An unchanged folder keeps what was read before. A new one is identified from a copy of its marker. */
        suspend fun noteInstalled(root: String) {
            val known =
                stores.library
                    .read()
                    .games
                    .filter { it.installedBy == pkg }
                    .associateBy { it.path }
            var cut = false
            val found =
                definition.installedGames.flatMap { folder ->
                    val walked = access.walk("$root/$folder", 1)
                    cut = cut || walked?.truncated == true
                    walked?.entries.orEmpty().filter { it.isDirectory }.mapNotNull { entry ->
                        val path = "$root/$folder/${entry.path}"
                        known[path]?.takeIf {
                            it.mtimeMs == entry.mtimeMs && it.identity != null && it.identifiedBy == scanner.version
                        } ?: installedGame(path, entry.mtimeMs)
                    }
                }
            // Games a listing that stopped short leaves out may still be installed.
            val unseen = if (cut) known.values.filter { game -> found.none { it.path == game.path } } else emptyList()
            stores.library.update { index ->
                index.copy(games = index.games.filter { it.installedBy != pkg } + found + unseen)
            }
        }

        private suspend fun installedGame(
            path: String,
            mtimeMs: Long,
        ): LocalGame? {
            val marker = definition.folderGames.firstOrNull { access.exists("$path/$it") } ?: return null
            val copy = File(tmp, "${path.hashCode()}/${marker.substringAfterLast('/')}").apply { parentFile.mkdirs() }
            access.copy("$path/$marker", copy)
            return scanner.installedGame(path, mtimeMs, marker, copy, pkg)
        }
    }
}
