package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.library.LocalGame
import java.io.File
import java.nio.file.Files

/**
 * What an emulator's own files say about its games, read while it syncs, as only then are its save
 * root and the helper at hand: the game folders its settings name, and the games installed in it.
 */
class EmulatorFolders(
    private val stores: SyncStores,
    private val scanner: LibraryScanner,
) {
    suspend fun note(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        access: SaveRootAccess,
    ) {
        noteFolders(definition, pkg, root, access)
        if (definition.installedGames.isNotEmpty()) {
            val tmp = Files.createTempDirectory("installed").toFile()
            try {
                Visit(definition, pkg, access, tmp).noteInstalled(root)
            } finally {
                tmp.deleteRecursively()
            }
        }
    }

    /** Keeps the folders the emulator's settings name; a change makes the next refresh rescan at once. */
    private suspend fun noteFolders(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        access: SaveRootAccess,
    ) {
        val folders =
            definition.gameFolders
                .flatMap { source -> access.readText(file(source.file, pkg, root))?.let(source::read).orEmpty() }
                .distinct()
        if (folders !=
            stores.settings
                .read()
                .emulatorFolders[pkg]
                .orEmpty()
        ) {
            stores.settings.update { it.copy(emulatorFolders = it.emulatorFolders + (pkg to folders)) }
            stores.times.update { it.copy(libraryMs = 0) }
        }
    }

    private inner class Visit(
        val definition: EmulatorDefinition,
        val pkg: String,
        val access: SaveRootAccess,
        val tmp: File,
    ) {
        /** An unchanged folder keeps what was read before; a new one is identified from a copy of its marker. */
        suspend fun noteInstalled(root: String) {
            val known =
                stores.library
                    .read()
                    .games
                    .filter { it.installedBy == pkg }
                    .associateBy { it.path }
            val found =
                definition.installedGames.flatMap { folder ->
                    access.walk("$root/$folder", 1)?.entries.orEmpty().filter { it.isDirectory }.mapNotNull { entry ->
                        val path = "$root/$folder/${entry.path}"
                        known[path]?.takeIf { it.mtimeMs == entry.mtimeMs } ?: installedGame(path, entry.mtimeMs)
                    }
                }
            stores.library.update { index -> index.copy(games = index.games.filter { it.installedBy != pkg } + found) }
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

    companion object {
        /** [template] resolved for [pkg], with `{root}` as the emulator's save root. */
        fun file(
            template: String,
            pkg: String,
            root: String,
        ): String = PathTemplate.resolve(template, pkg).replace("{root}", root)
    }
}
