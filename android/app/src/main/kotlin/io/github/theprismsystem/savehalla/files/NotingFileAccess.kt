package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.PosixFileAccess
import com.nendo.sigil.SigilFileAccess
import com.nendo.sigil.SigilFolderFileAccess
import com.nendo.sigil.SigilPartFileAccess
import com.nendo.sigil.SigilReadable
import com.nendo.sigil.SigilRenameFileAccess
import com.nendo.sigil.SigilStreamFileAccess

/**
 * This access, telling [note] the full path of each file before it's written or removed, so a restore
 * that stops partway can be undone. Sigil asks what an access can do by its interfaces, so each kind gets a
 * wrapper with the same ones.
 */
fun SigilFileAccess.noting(note: (String) -> Unit): SigilFileAccess =
    when (this) {
        is PosixFileAccess -> NotingPosixAccess(note)
        is RootFileAccess -> NotingRootAccess(this, note)
        is RedirectedFileAccess -> NotingRedirectedAccess(this, note)
        else -> NotingAccess(this, note)
    }

private open class NotingAccess(
    private val access: SigilFileAccess,
    private val note: (String) -> Unit,
) : SigilFileAccess by access {
    override fun write(
        root: String,
        path: String,
        data: ByteArray,
    ): Boolean {
        noteWrite(root, path)
        return access.write(root, path, data)
    }

    /** Sigil names a folder with a "/" at the end. It removes one only once it's empty. */
    override fun remove(
        root: String,
        path: String,
    ): Boolean {
        if (!path.endsWith("/")) noteWrite(root, path)
        return access.remove(root, path)
    }

    protected fun noteWrite(
        root: String,
        path: String,
    ) = note(join(root, path))
}

private open class NotingStreamAccess(
    private val access: SigilStreamFileAccess,
    note: (String) -> Unit,
) : NotingAccess(access, note),
    SigilStreamFileAccess {
    override fun open(
        root: String,
        path: String,
    ): SigilReadable? = access.open(root, path)

    override fun writeFrom(
        root: String,
        path: String,
        source: SigilReadable,
    ): Boolean {
        noteWrite(root, path)
        return access.writeFrom(root, path, source)
    }
}

private class NotingRootAccess(
    private val access: RootFileAccess,
    note: (String) -> Unit,
) : NotingStreamAccess(access, note),
    SigilPartFileAccess,
    SigilFolderFileAccess {
    override fun writeAt(
        root: String,
        path: String,
        offset: Long,
        data: ByteArray,
    ): Boolean {
        noteWrite(root, path)
        return access.writeAt(root, path, offset, data)
    }

    override fun makeFolder(
        root: String,
        path: String,
    ): Boolean = access.makeFolder(root, path)
}

private class NotingRedirectedAccess(
    private val access: RedirectedFileAccess,
    note: (String) -> Unit,
) : NotingAccess(access, note),
    SigilFolderFileAccess {
    override fun makeFolder(
        root: String,
        path: String,
    ): Boolean = access.makeFolder(root, path)
}

private class NotingPosixAccess(
    note: (String) -> Unit,
) : NotingStreamAccess(PosixFileAccess, note),
    SigilPartFileAccess,
    SigilRenameFileAccess,
    SigilFolderFileAccess {
    override fun writeAt(
        root: String,
        path: String,
        offset: Long,
        data: ByteArray,
    ): Boolean {
        noteWrite(root, path)
        return PosixFileAccess.writeAt(root, path, offset, data)
    }

    override fun rename(
        root: String,
        from: String,
        to: String,
    ): Boolean {
        noteWrite(root, to)
        return PosixFileAccess.rename(root, from, to)
    }

    override fun makeFolder(
        root: String,
        path: String,
    ): Boolean = PosixFileAccess.makeFolder(root, path)
}
