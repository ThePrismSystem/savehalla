package io.github.theprismsystem.savehalla.core.sync

/**
 * Folders below a save root that the emulator keeps somewhere else: the relative path a layout
 * expects, such as `saves/<title id>`, to the real folder the player picked. Sigil and the backup
 * see one root, and each path is read from where the save really is.
 */
data class Redirects(
    val folders: Map<String, String>,
) {
    /** Where [relative] below [root] really is: the longest redirected folder that holds it wins. */
    fun real(
        root: String,
        relative: String,
    ): String {
        val key = keyOf(relative) ?: return if (relative.isEmpty()) root else "$root/$relative"
        val rest = relative.removePrefix(key).removePrefix("/")
        val folder = folders.getValue(key)
        return if (rest.isEmpty()) folder else "$folder/$rest"
    }

    /** The redirected folders below [relative], relative to it. */
    fun below(relative: String): List<String> =
        folders.keys
            .filter { relative.isEmpty() || it.startsWith("$relative/") }
            .map { if (relative.isEmpty()) it else it.removePrefix("$relative/") }
            .filter { it.isNotEmpty() }

    private fun keyOf(relative: String): String? =
        folders.keys.filter { relative == it || relative.startsWith("$it/") }.maxByOrNull { it.length }

    /** [access] reading [root] through these redirects, or [access] itself when there are none. */
    fun over(
        access: SaveRootAccess,
        root: String,
    ): SaveRootAccess = if (folders.isEmpty()) access else RedirectedRootAccess(access, root, this)
}
