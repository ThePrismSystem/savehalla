package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.PosixFileAccess
import com.nendo.sigil.SigilReadable
import com.nendo.sigil.SigilStreamFileAccess
import io.github.theprismsystem.savehalla.core.files.WholeFile
import java.io.File
import java.io.InputStream

/** File access that also reads and sets file times, for units that carry them, such as an Xbox drive's. */
interface TimedFileAccess : SigilStreamFileAccess {
    /** The file's time, or null when it isn't there. */
    fun mtime(
        root: String,
        path: String,
    ): Long?

    fun write(
        root: String,
        path: String,
        content: InputStream,
        mtimeMs: Long,
    )
}

/** The files that the app reaches itself, such as those in shared storage. */
object PlainFileAccess : TimedFileAccess, SigilStreamFileAccess by PosixFileAccess {
    override fun mtime(
        root: String,
        path: String,
    ): Long? = File(join(root, path)).takeIf { it.isFile }?.lastModified()

    override fun write(
        root: String,
        path: String,
        content: InputStream,
        mtimeMs: Long,
    ) = WholeFile.write(File(join(root, path)), content, mtimeMs)
}

/** What is in this file from its start, read in parts. */
internal fun SigilReadable.stream(): InputStream =
    object : InputStream() {
        private var position = 0L

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and BYTE }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            val count = this@stream.read(position, buffer, offset, length)
            if (count <= 0) return -1
            position += count
            return count
        }

        override fun close() = this@stream.close()
    }

private const val BYTE = 0xFF
