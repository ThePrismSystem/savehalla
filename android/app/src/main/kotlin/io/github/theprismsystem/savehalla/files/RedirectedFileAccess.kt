package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.SigilFileAccess
import com.nendo.sigil.SigilFileEntry
import com.nendo.sigil.SigilFolderFileAccess
import io.github.theprismsystem.savehalla.core.sync.Redirects

/**
 * Sigil's view of a save root whose [redirects] are read where they really are. Those folders can
 * be on the helper's side or among plain files, so [pick] gives the access for each real path.
 */
class RedirectedFileAccess(
    private val redirects: Redirects,
    private val pick: (String) -> SigilFileAccess,
) : SigilFolderFileAccess {
    private fun <T> at(
        root: String,
        path: String,
        call: SigilFileAccess.(String, String) -> T,
    ): T {
        val real = redirects.real(root, path)
        return pick(real).call(real.substringBeforeLast('/'), real.substringAfterLast('/'))
    }

    override fun list(
        root: String,
        path: String,
    ): List<SigilFileEntry>? {
        val moved = redirects.below(path).map { it.substringBefore('/') }.distinct()
        val own = at(root, path) { r, p -> list(r, p) }?.filter { it.name !in moved }
        val present =
            moved
                .filter { name -> at(root, if (path.isEmpty()) name else "$path/$name") { r, p -> list(r, p) } != null }
                .map { SigilFileEntry(it, true) }
        return if (own == null && present.isEmpty()) null else own.orEmpty() + present
    }

    override fun read(
        root: String,
        path: String,
    ): ByteArray? = at(root, path) { r, p -> read(r, p) }

    override fun write(
        root: String,
        path: String,
        data: ByteArray,
    ): Boolean = at(root, path) { r, p -> write(r, p, data) }

    /** A [path] that ends in "/" is an empty folder, and has to stay one on the way. */
    override fun remove(
        root: String,
        path: String,
    ): Boolean = at(root, path.removeSuffix("/")) { r, p -> remove(r, if (path.endsWith("/")) "$p/" else p) }

    override fun makeFolder(
        root: String,
        path: String,
    ): Boolean = at(root, path) { r, p -> (this as? SigilFolderFileAccess)?.makeFolder(r, p) ?: false }
}
