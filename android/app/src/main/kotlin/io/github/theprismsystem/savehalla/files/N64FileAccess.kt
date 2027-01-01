package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.SigilFileAccess
import com.nendo.sigil.SigilFileEntry
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.library.N64Rom

/** Sigil's view of Gopher64's saves of [rom]: under sigil's names, and with SRAM and flash in the order it knows. */
@DeviceOnly
class N64FileAccess(
    private val rom: N64Rom,
    private val inner: SigilFileAccess,
) : SigilFileAccess {
    override fun list(
        root: String,
        path: String,
    ): List<SigilFileEntry>? = inner.list(root, path)?.map { SigilFileEntry(rom.forSigil(it.name), it.isDirectory) }

    override fun read(
        root: String,
        path: String,
    ): ByteArray? = inner.read(root, rom.onDevice(path))?.let { N64Rom.turnedForSigil(path, it) }

    override fun write(
        root: String,
        path: String,
        data: ByteArray,
    ): Boolean = inner.write(root, rom.onDevice(path), N64Rom.turnedForSigil(path, data))

    override fun remove(
        root: String,
        path: String,
    ): Boolean = inner.remove(root, rom.onDevice(path))
}
