package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.PosixFileAccess
import com.nendo.sigil.SigilFileAccess
import io.github.theprismsystem.savehalla.core.files.RootPaths
import io.github.theprismsystem.savehalla.core.helper.HelperSession

/** How sigil reaches a save root: the root helper for app-private folders, plain files elsewhere. */
object FileAccessFor {
    fun pick(
        root: String,
        session: HelperSession,
    ): SigilFileAccess = if (RootPaths.needsRoot(root)) RootFileAccess(session) else PosixFileAccess

    /** As [pick], for the files that SaveHalla packs itself, which keep their times. */
    fun timed(
        path: String,
        session: HelperSession,
    ): TimedFileAccess = if (RootPaths.needsRoot(path)) RootFileAccess(session) else PlainFileAccess
}
