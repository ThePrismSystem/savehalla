package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.sync.DocumentTree

/**
 * Where RetroArch writes one kind of file: [folder], or the content's own folder when null or
 * [inContentDir], then a folder named after the content's folder ([byContent]) and the core ([byCore]).
 */
data class Sorting(
    val folder: String?,
    val byCore: Boolean,
    val byContent: Boolean,
    val inContentDir: Boolean,
) {
    /** The folder RetroArch writes [content]'s file to while the core named [library] runs it (runloop.c). */
    fun folderFor(
        content: String,
        library: String,
    ): String {
        val contentDir = content.substringBeforeLast('/')
        val base = if (folder == null || inContentDir) contentDir else folder
        val withContent = if (byContent) "$base/${contentDir.substringAfterLast('/')}" else base
        return if (byCore) "$withContent/$library" else withContent
    }
}

/** RetroArch's own sync with a WebDAV server at [url]. [syncsSaves] covers saves and states alike. */
data class CloudSync(
    val url: String,
    val syncsSaves: Boolean,
) {
    /** It sends saves and states to the RomM server at [serverUrl], through RomM's RetroArch sync path. */
    fun coversRomm(serverUrl: String): Boolean =
        syncsSaves && "${url.trimEnd('/')}/".startsWith("${serverUrl.trimEnd('/')}$SYNC_PATH", ignoreCase = true)

    private companion object {
        const val SYNC_PATH = "/api/sync/retroarch/"
    }
}

/** Which files hold a core's options: [shared] for every core, and `.opt` files with [perCore] and [perGame] on. */
data class CoreOptionFiles(
    val shared: String,
    val perCore: Boolean,
    val perGame: Boolean,
)

/**
 * What SaveHalla reads from retroarch.cfg. Folders are absolute: `default` and a `:` prefix mean the config's own.
 * [overridesDir] holds the override files, `<core>/<core, content folder or game>.cfg`, and the core options,
 * in `.opt` files named the same way.
 */
data class RetroArchConfig(
    val saves: Sorting,
    val states: Sorting,
    /** Where the history can be, the first that is there counting. */
    val historyFiles: List<String>,
    val playlistDir: String,
    /** The folder of the play time logs, `<core>/<game>.lrtl`. */
    val playLogDir: String,
    val infoDir: String,
    /** The folder of the installed cores. */
    val coresDir: String,
    val cloudSync: CloudSync?,
    val overridesDir: String,
    /** The system folder, or null for the content's own. */
    val systemDir: String?,
    /** Whether RetroArch loads override files. */
    val overrides: Boolean,
    val coreOptions: CoreOptionFiles,
    /** Whether a game starts from its automatic state. Without the setting that isn't known, and counts as on. */
    val loadsAutoState: Boolean,
) {
    companion object {
        /** RetroArch's history playlist, named in the config or in its default folder. */
        const val HISTORY = "content_history.lpl"

        /** The folders RetroArch checks when it starts, and leaves for its own when it can't use them. */
        val SAVED_TO = listOf("savefile_directory", "savestate_directory")
        private val LINE = Regex("""^([^\s#]+)\s+=(.*)$""")

        /** A value in quotes, or up to the first space. A comment can follow either. */
        private val VALUE = Regex("""^\s*(?:"([^"]*)|([^\s#]*))""")
        private const val HISTORY_FOLDER = "content_history_directory"

        /** [root] holds retroarch.cfg. [appData] is RetroArch's private folder, home of its history and core info. */
        fun parse(
            text: String,
            root: String,
            appData: String,
            home: String = root,
        ): RetroArchConfig = parse(listOf(text), root, appData, home)

        /**
         * The `key = "value"` lines of a RetroArch settings or core options file. The first of a repeated key counts
         * (config_file.c, config_file_from_string_internal).
         */
        fun values(text: String): Map<String, String> =
            text
                .lineSequence()
                .mapNotNull { LINE.matchEntire(it.trim()) }
                .groupBy({ it.groupValues[1] }, { valueOf(it.groupValues[2]) })
                .mapValues { it.value.first() }

        /** The value at the start of [text], without its quotes (config_file.c, config_file_extract_value). */
        internal fun valueOf(text: String): String =
            VALUE
                .find(text)
                ?.groupValues
                .orEmpty()
                .drop(1)
                .joinToString("")

        /**
         * [texts] are retroarch.cfg and then the override files RetroArch loads, a later one's settings winning.
         * [home] holds the default folders of a setting that isn't there. RetroArch passes over a folder
         * for saves or states that it can't use, and [unusable] has those settings' values. What an earlier
         * text set stays, or else its default folder (configuration.c, config_load_override).
         */
        fun parse(
            texts: List<String>,
            root: String,
            appData: String,
            home: String = root,
            unusable: Set<String> = emptySet(),
        ): RetroArchConfig {
            val values =
                texts
                    .map { text -> values(text).filterNot { (key, value) -> key in SAVED_TO && value in unusable } }
                    .fold(emptyMap<String, String>()) { all, more -> all + more }
            val settings = Settings(values, root)
            val playlists = settings.folder("playlist_directory", "$home/playlists") ?: "$home/playlists"
            return RetroArchConfig(
                Sorting(
                    settings.folder("savefile_directory", "$home/saves"),
                    settings.flag("sort_savefiles_enable", true),
                    settings.flag("sort_savefiles_by_content_enable", false),
                    settings.flag("savefiles_in_content_dir", false),
                ),
                Sorting(
                    settings.folder("savestate_directory", "$home/states"),
                    settings.flag("sort_savestates_enable", true),
                    settings.flag("sort_savestates_by_content_enable", false),
                    settings.flag("savestates_in_content_dir", false),
                ),
                historyFiles(settings, playlists, appData),
                playlists,
                settings.folder("runtime_log_directory", "$playlists/logs") ?: "$playlists/logs",
                settings.folder("libretro_info_path", "$appData/info") ?: "$appData/info",
                settings.folder("libretro_directory", "$appData/cores") ?: "$appData/cores",
                cloudSync(values, settings),
                // Empty means the folder retroarch.cfg is in.
                settings.folder("rgui_config_directory", "$home/config") ?: root,
                settings
                    .folder("system_directory", "$home/system")
                    .takeUnless { settings.flag("systemfiles_in_content_dir", false) },
                settings.flag("auto_overrides_enable", true),
                CoreOptionFiles(
                    settings.file("core_options_path") ?: "$root/retroarch-core-options.cfg",
                    perCore = !settings.flag("global_core_options", false),
                    perGame = settings.flag("game_specific_options", true),
                ),
                settings.flag("savestate_auto_load", true),
            )
        }

        /**
         * A folder that the player set wins over the file (configuration.c, config_load_file), though older versions
         * did that the other way round. Without a path, both use the default file, which newer ones have in
         * the playlists' `builtin` folder.
         */
        private fun historyFiles(
            settings: Settings,
            playlists: String,
            appData: String,
        ): List<String> {
            val folder = settings.folder(HISTORY_FOLDER, "")?.takeIf { it.isNotEmpty() }
            val path = settings.file("content_history_path")
            return listOfNotNull(folder?.let { "$it/$HISTORY" }) +
                (path?.let(::listOf) ?: listOf("$playlists/builtin/$HISTORY", "$appData/$HISTORY"))
        }

        private fun cloudSync(
            values: Map<String, String>,
            settings: Settings,
        ): CloudSync? =
            values["webdav_url"]
                ?.takeIf {
                    settings.flag("cloud_sync_enable", false) && values["cloud_sync_driver"] == "webdav"
                }?.let { CloudSync(it, settings.flag("cloud_sync_sync_saves", true)) }
    }

    private class Settings(
        private val values: Map<String, String>,
        private val root: String,
    ) {
        fun flag(
            key: String,
            default: Boolean,
        ): Boolean =
            when (values[key]) {
                "true", "1" -> true
                "false", "0" -> false
                // RetroArch keeps its default for any other value (config_file.c, config_get_bool).
                else -> default
            }

        /** A folder setting. An empty one is null, which for saves and states means the content's folder. */
        fun folder(
            key: String,
            default: String,
        ): String? =
            when (val value = values[key]) {
                null, "default" -> default
                "" -> null
                else -> path(value)
            }?.trimEnd('/')

        /** A file setting. An empty one is null. */
        fun file(key: String): String? = values[key]?.takeIf { it.isNotEmpty() }?.let(::path)

        /** `:` starts a path in the config's own folder. A `saf://` folder is one on shared storage. */
        private fun path(value: String): String =
            if (value.startsWith(":")) root + value.removePrefix(":") else DocumentTree.toPath(value) ?: value
    }
}
