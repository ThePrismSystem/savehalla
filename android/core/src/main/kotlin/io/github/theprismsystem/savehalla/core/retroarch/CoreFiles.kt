package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.entriesIn

/**
 * RetroArch's own files for a core, in `<core>/` in the config folder. The override files are
 * `<core>.cfg`, `<content folder>.cfg` and `<game>.cfg`, loaded in that order (configuration.c,
 * config_load_override). The core options are in `.opt` files. Each core's folder is listed
 * once, and only the files in it are read.
 */
internal class CoreFiles(
    private val access: SaveRootAccess,
    private val config: RetroArchConfig,
) {
    private val dir = config.overridesDir
    private val listed = HashMap<String, Set<String>>()
    private val read = HashMap<String, String?>()

    private suspend fun namesIn(library: String): Set<String> =
        listed.getOrPut(library) {
            access
                .entriesIn("$dir/$library")
                .filter { !it.isDirectory }
                .map { it.path }
                .toSet()
        }

    private suspend fun text(path: String): String? = read.getOrPut(path) { access.configText(path) }

    private fun folderOf(content: String) = content.substringBeforeLast('/').substringAfterLast('/')

    suspend fun overrides(
        library: String,
        content: String,
    ): List<String> {
        if (!config.overrides) return emptyList()
        val names = namesIn(library)
        return listOf(library, folderOf(content), stemOf(content))
            .map { "$it.cfg" }
            .filter { it in names }
            .mapNotNull { text("$dir/$library/$it") }
    }

    /**
     * The options that move saves, from the one file RetroArch takes them from (runloop.c,
     * runloop_init_core_options_path): the game's, its folder's, the core's or the shared one.
     */
    suspend fun options(
        library: String,
        content: String,
        files: CoreOptionFiles,
    ): Map<String, String> {
        val names = namesIn(library)
        val own =
            (if (files.perGame) listOf(stemOf(content), folderOf(content)) else emptyList()) +
                (if (files.perCore) listOf(library) else emptyList())
        val file = own.map { "$it.opt" }.firstOrNull { it in names }?.let { "$dir/$library/$it" } ?: files.shared
        return text(file)?.let(CoreSaves::optionsIn).orEmpty()
    }
}
