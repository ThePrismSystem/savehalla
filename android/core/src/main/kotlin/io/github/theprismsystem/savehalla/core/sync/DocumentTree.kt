package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** Turns a storage document tree link, which some emulators store for their folder, into a file path. */
object DocumentTree {
    private const val PREFIX = "content://com.android.externalstorage.documents/tree/"
    private const val PRIMARY = "primary"

    /** The path for [link]; a path is returned as it is, and a link to another provider gives null. */
    fun toPath(
        link: String,
        shared: String = PathTemplate.SHARED,
    ): String? =
        when {
            link.startsWith("/") -> link
            link.startsWith(PREFIX) -> {
                val tree = URLDecoder.decode(link.removePrefix(PREFIX).substringBefore('/'), StandardCharsets.UTF_8)
                val volume = tree.substringBefore(':')
                val folder = tree.substringAfter(':', "")
                val base = if (volume == PRIMARY) shared else "/storage/$volume"
                if (folder.isEmpty()) base else "$base/$folder"
            }
            else -> null
        }
}
