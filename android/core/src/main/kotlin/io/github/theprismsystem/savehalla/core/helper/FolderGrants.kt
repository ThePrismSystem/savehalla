package io.github.theprismsystem.savehalla.core.helper

/**
 * The folders Android lets an app reach that it can't by its permissions: [trees] are the document tree links
 * the player picked in it. An app with [allFiles] access reaches shared storage by path without them.
 */
data class FolderGrants(
    val trees: Set<String>,
    val allFiles: Boolean,
) {
    companion object {
        private const val HEADER = "ACTIVITY MANAGER URI PERMISSIONS"
        private val LINK = Regex("""UriPermission\{\S+ (content://\S+/tree/\S+)""")
        private val TARGET = Regex("""targetPkg=(\S+)""")

        /** The tree links [pkg] holds in what `dumpsys activity permissions` says. Null when that isn't the list. */
        fun treesIn(
            dump: String,
            pkg: String,
        ): Set<String>? {
            if (HEADER !in dump) return null
            var link: String? = null
            val held = linkedSetOf<String>()
            dump.lineSequence().forEach { line ->
                LINK.find(line)?.let { link = it.groupValues[1] }
                    ?: TARGET.find(line)?.let { target ->
                        if (target.groupValues[1] == pkg) link?.let(held::add)
                        link = null
                    }
            }
            return held
        }
    }
}
