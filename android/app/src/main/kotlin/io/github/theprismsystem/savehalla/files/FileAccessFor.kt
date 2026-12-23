package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.PosixFileAccess
import com.nendo.sigil.SigilFileAccess
import io.github.theprismsystem.savehalla.core.helper.HelperSession

/** How sigil reaches a save root: the root helper for app-private folders, plain files elsewhere. */
object FileAccessFor {
    fun pick(
        root: String,
        session: HelperSession,
    ): SigilFileAccess = if (needsRoot(root)) RootFileAccess(session) else PosixFileAccess

    private fun needsRoot(root: String): Boolean =
        root.startsWith("/data/") || root.endsWith("/Android/data") || "/Android/data/" in root
}
