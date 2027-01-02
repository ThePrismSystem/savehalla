package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import java.io.IOException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** Turns a storage document tree link, which some emulators store for their folder, into a file path. */
object DocumentTree {
    private const val PREFIX = "content://com.android.externalstorage.documents/tree/"
    private const val PRIMARY = "primary"

    /** ExternalStorageProvider's root for the primary volume's Documents folder (ROOT_ID_HOME). */
    private const val HOME = "home"
    private const val SAF = "saf://"
    private const val SCUMMVM = "/saf/"

    /**
     * The path for [link]. A path is returned as it is. A link to another provider, or one with a
     * broken `%` escape, gives null.
     */
    fun toPath(
        link: String,
        shared: String = PathTemplate.SHARED,
    ): String? =
        when {
            link.startsWith(SCUMMVM) -> fromScummVm(link.removePrefix(SCUMMVM), shared)
            link.startsWith("/") -> link
            link.startsWith(SAF) -> fromSaf(link.removePrefix(SAF), shared)
            link.startsWith(
                PREFIX,
            ) -> decoded(link.removePrefix(PREFIX).substringBefore('/'))?.let { fromTree(it, shared) }
            else -> null
        }

    /**
     * [path] as Android's own name for shared storage has it. Settings can have one of the links to it, and two
     * that name one folder are to compare as the same.
     */
    fun real(path: String): String =
        LINKS.firstOrNull { path == it || path.startsWith("$it/") }?.let { PathTemplate.SHARED + path.removePrefix(it) }
            ?: path

    private val LINKS = listOf("/sdcard", "/mnt/sdcard", "/storage/self/primary")

    /** The folder the player picked for [link], as `volume:path`. Null for a path or a link to another provider. */
    fun pickedFolder(link: String): String? =
        when {
            link.startsWith(PREFIX) -> decoded(link.removePrefix(PREFIX).substringBefore('/'))?.trimEnd('/')
            link.startsWith(SAF) ->
                decoded(link.removePrefix(SAF).substringBefore('/').replace("+", "%2B"))?.let(::pickedFolder)
            else -> null
        }

    /** The path of [link]'s folder below its volume, such as `roms/psp`. Null for a path or another link. */
    fun belowVolume(link: String): String? = pickedFolder(link)?.substringAfter(':', "")

    /**
     * The path a setting's [value] names, or null for one that is no absolute path. A link SaveHalla can't
     * turn into a path throws, as the saves are somewhere it can't look.
     */
    fun settingPath(value: String): String? =
        toPath(value) ?: if ("://" in value) {
            throw IOException("The emulator's settings name a folder SaveHalla can't reach: $value")
        } else {
            null
        }

    /** The path for a decoded tree ID, such as `primary:Azahar`. */
    private fun fromTree(
        tree: String,
        shared: String,
    ): String {
        val volume = tree.substringBefore(':')
        val folder = tree.substringAfter(':', "")
        val base =
            when (volume) {
                PRIMARY -> shared
                HOME -> "$shared/Documents"
                else -> "/storage/$volume"
            }
        return if (folder.isEmpty()) base else "$base/$folder"
    }

    /**
     * RetroArch's form of a folder it reached through a document tree. It is the tree link with `%`
     * and `/` escaped, then a `/` and the folder under the tree (vfs_implementation_saf.c).
     */
    private fun fromSaf(
        rest: String,
        shared: String,
    ): String? {
        val tree = decoded(rest.substringBefore('/').replace("+", "%2B")) ?: return null
        val under = rest.substringAfter('/', "").trimEnd('/')
        return toPath(tree, shared)?.let { if (under.isEmpty()) it else "$it/$under" }
    }

    /** ScummVM's form: the escaped ID of the tree, then a `/` and the folder under it (android-saf-fs.cpp). */
    private fun fromScummVm(
        rest: String,
        shared: String,
    ): String? {
        val tree = decoded(rest.substringBefore('/').replace("+", "%2B"))?.takeIf { ':' in it } ?: return null
        return (fromTree(tree, shared).trimEnd('/') + "/" + rest.substringAfter('/', "")).trimEnd('/')
    }

    /** [text] with its `%` escapes decoded, or null when one is broken, as in a damaged settings file. */
    private fun decoded(text: String): String? =
        try {
            URLDecoder.decode(text, StandardCharsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            null
        }
}
