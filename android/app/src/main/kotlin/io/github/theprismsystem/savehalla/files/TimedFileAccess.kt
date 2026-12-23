package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.SigilFileAccess

/** File access that also reads and sets file times, for units that carry them, such as an Xbox drive's. */
interface TimedFileAccess : SigilFileAccess {
    /** The file's time, or null when it isn't there. */
    fun mtime(
        root: String,
        path: String,
    ): Long?

    fun write(
        root: String,
        path: String,
        data: ByteArray,
        mtimeMs: Long,
    ): Boolean
}
