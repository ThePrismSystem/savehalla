package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** The [core] RetroArch plays a game with. [inside] is the file it opened in a zip, which names the saves. */
data class PlayedWith(
    val core: String,
    val inside: String? = null,
)

/** Which core RetroArch plays each game with, from its history and playlists, and what a core calls itself. */
object RetroArchHistory {
    private val SUFFIXES = listOf("_libretro_android.so", "_libretro.so")
    private val ARCHIVE = Regex("""^(.*\.(?:zip|7z|apk))#(.+)$""", RegexOption.IGNORE_CASE)

    /** The cores whose `.info` file has another name than the core gives itself, which is the one RetroArch uses. */
    private val OWN_NAMES =
        mapOf(
            "mupen64plus_next_gles3" to "Mupen64Plus-Next",
            "mupen64plus_next_gles2" to "Mupen64Plus-Next",
        )
    private val CORENAME = Regex("""^corename\s*=\s*"(.*)"\s*$""", RegexOption.MULTILINE)

    /**
     * Content path to core from one `.lpl` file, or null when it can't be read as one. The first entry
     * for a path wins: history lists newest first. An entry with no core of its own has the playlist's.
     */
    fun cores(lpl: String): Map<String, PlayedWith>? {
        val playlist =
            try {
                Json.parseToJsonElement(lpl).jsonObject.also { it["items"]?.jsonArray }
            } catch (_: IllegalArgumentException) {
                // Not JSON, or JSON of another shape.
                return null
            }
        val usual = playlist["default_core_path"].text()?.let(::coreName)
        val cores = LinkedHashMap<String, PlayedWith>()
        playlist["items"]?.jsonArray.orEmpty().forEach { item ->
            val fields = item as? JsonObject ?: return@forEach
            val path = fields["path"].text()
            val core = fields["core_path"].text()?.let(::coreName) ?: usual
            if (!path.isNullOrEmpty() && core != null) {
                // The file RetroArch was given, then the one it opened inside when that's an archive.
                val parts = ARCHIVE.matchEntire(path)?.groupValues?.drop(1) ?: listOf(path)
                val file = parts.first()
                // A game opened through Android's folder picker has a link in place of its path.
                cores.putIfAbsent(DocumentTree.toPath(file) ?: file, PlayedWith(core, parts.getOrNull(1)))
            }
        }
        return cores
    }

    /** The history's cores, then each playlist's for games the history doesn't name. */
    fun merge(
        history: Map<String, PlayedWith>,
        playlists: List<Map<String, PlayedWith>>,
    ): Map<String, PlayedWith> = playlists.fold(history) { known, playlist -> playlist + known }

    /** The name RetroArch gives [core]'s folders: the `corename` in its `.info` file, but for a few cores. */
    fun libraryName(
        core: String,
        info: String,
    ): String? = OWN_NAMES[core] ?: infoName(info)

    /** The `corename` in an [info] file. */
    fun infoName(info: String): String? =
        CORENAME
            .find(info)
            ?.groupValues
            ?.get(1)
            ?.ifEmpty { null }

    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull

    /** The core in the file at [corePath], or null for another file. */
    fun coreName(corePath: String): String? {
        val file = corePath.substringAfterLast('/')
        return SUFFIXES.firstOrNull { file.endsWith(it) }?.let { file.removeSuffix(it) }
    }
}
