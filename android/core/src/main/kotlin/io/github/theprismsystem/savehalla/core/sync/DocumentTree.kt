package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** Turns a storage document tree link, which some emulators store for their folder, into a file path. */
object DocumentTree {
    private const val PREFIX = "content://com.android.externalstorage.documents/tree/"
    private const val PRIMARY = "primary"

    /** ExternalStorageProvider's root for the primary volume's Documents folder (ROOT_ID_HOME). */
    private const val HOME = "home"
    private const val SAF = "saf://"

    /** The path for [link]; a path is returned as it is, and a link to another provider gives null. */
    fun toPath(
        link: String,
        shared: String = PathTemplate.SHARED,
    ): String? =
        when {
            link.startsWith("/") -> link
            link.startsWith(SAF) -> fromSaf(link.removePrefix(SAF), shared)
            link.startsWith(PREFIX) -> {
                val tree = URLDecoder.decode(link.removePrefix(PREFIX).substringBefore('/'), StandardCharsets.UTF_8)
                val volume = tree.substringBefore(':')
                val folder = tree.substringAfter(':', "")
                val base =
                    when (volume) {
                        PRIMARY -> shared
                        HOME -> "$shared/Documents"
                        else -> "/storage/$volume"
                    }
                if (folder.isEmpty()) base else "$base/$folder"
            }
            else -> null
        }

    /**
     * RetroArch's form of a folder it reached through a document tree: the tree link with `%` and `/`
     * escaped, then a `/` and the folder under the tree (vfs_implementation_saf.c).
     */
    private fun fromSaf(
        rest: String,
        shared: String,
    ): String? {
        val tree = URLDecoder.decode(rest.substringBefore('/').replace("+", "%2B"), StandardCharsets.UTF_8)
        val under = rest.substringAfter('/', "").trimEnd('/')
        return toPath(tree, shared)?.let { if (under.isEmpty()) it else "$it/$under" }
    }
}
