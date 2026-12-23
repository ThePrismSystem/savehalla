package io.github.theprismsystem.savehalla.core.retroarch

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

/** RetroArch's own sync with a WebDAV server at [url]; [syncsSaves] covers saves and states alike. */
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

/** What SaveHalla reads from retroarch.cfg. Folders are absolute: `default` and a `:` prefix mean the config's own. */
data class RetroArchConfig(
    val saves: Sorting,
    val states: Sorting,
    val historyDir: String,
    val playlistDir: String,
    val infoDir: String,
    val cloudSync: CloudSync?,
) {
    companion object {
        private val LINE = Regex("""^(\w+)\s*=\s*"?([^"]*)"?$""")

        /** [root] holds retroarch.cfg; [appData] is RetroArch's private folder, home of its history and core info. */
        fun parse(
            text: String,
            root: String,
            appData: String,
        ): RetroArchConfig {
            val values =
                text.lineSequence().mapNotNull { LINE.matchEntire(it.trim()) }.associate {
                    it.groupValues[1] to
                        it.groupValues[2]
                }
            val settings = Settings(values, root)
            return RetroArchConfig(
                Sorting(
                    settings.folder("savefile_directory", "$root/saves"),
                    settings.flag("sort_savefiles_enable", true),
                    settings.flag("sort_savefiles_by_content_enable", false),
                    settings.flag("savefiles_in_content_dir", false),
                ),
                Sorting(
                    settings.folder("savestate_directory", "$root/states"),
                    settings.flag("sort_savestates_enable", true),
                    settings.flag("sort_savestates_by_content_enable", false),
                    settings.flag("savestates_in_content_dir", false),
                ),
                settings.folder("content_history_dir", appData) ?: appData,
                settings.folder("playlist_directory", "$root/playlists") ?: "$root/playlists",
                settings.folder("libretro_info_path", "$appData/info") ?: "$appData/info",
                cloudSync(values, settings),
            )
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
        ): Boolean = values[key]?.let { it == "true" } ?: default

        /** A folder setting; an empty one is null, which for saves and states means the content's folder. */
        fun folder(
            key: String,
            default: String,
        ): String? =
            when (val value = values[key]) {
                null, "default" -> default
                "" -> null
                else -> if (value.startsWith(":")) root + value.removePrefix(":") else value
            }?.trimEnd('/')
    }
}
