package io.github.theprismsystem.savehalla.core.retroarch

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Which core RetroArch plays each game with, from its history and playlists, and what a core calls itself. */
object RetroArchHistory {
    private val SUFFIXES = listOf("_libretro_android.so", "_libretro.so")
    private val CORENAME = Regex("""^corename\s*=\s*"(.*)"\s*$""", RegexOption.MULTILINE)

    /** Content path to core name from one `.lpl` file. The first entry for a path wins: history lists newest first. */
    fun cores(lpl: String): Map<String, String> {
        val items =
            try {
                Json
                    .parseToJsonElement(lpl)
                    .jsonObject["items"]
                    ?.jsonArray
                    .orEmpty()
            } catch (_: SerializationException) {
                emptyList()
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
        val cores = LinkedHashMap<String, String>()
        items.forEach { item ->
            val fields = item as? JsonObject ?: return@forEach
            val path = fields["path"]?.jsonPrimitive?.contentOrNull
            val core = fields["core_path"]?.jsonPrimitive?.contentOrNull?.let(::coreName)
            if (!path.isNullOrEmpty() && core != null) cores.putIfAbsent(path.substringBefore('#'), core)
        }
        return cores
    }

    /** The history's cores, then each playlist's for games the history doesn't name. */
    fun merge(
        history: Map<String, String>,
        playlists: List<Map<String, String>>,
    ): Map<String, String> = playlists.fold(history) { known, playlist -> playlist + known }

    /** The `corename` in a core's `.info` file, which RetroArch names that core's save folders after. */
    fun libraryName(info: String): String? =
        CORENAME
            .find(info)
            ?.groupValues
            ?.get(1)
            ?.ifEmpty { null }

    private fun coreName(corePath: String): String? {
        val file = corePath.substringAfterLast('/')
        return SUFFIXES.firstOrNull { file.endsWith(it) }?.let { file.removeSuffix(it) }
    }
}
