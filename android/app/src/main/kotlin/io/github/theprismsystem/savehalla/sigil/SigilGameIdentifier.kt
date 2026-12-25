package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.Sigil
import com.nendo.sigil.SigilException
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.library.GameIdentifier
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.RandomAccessFile

@DeviceOnly
class SigilGameIdentifier : GameIdentifier {
    override val version: String get() = Sigil.version()

    override fun identify(
        path: String,
        platform: String?,
    ): GameIdentity? =
        try {
            Sigil.extractOrThrow(path, platform).let {
                GameIdentity(it.platformSlug, it.titleId, it.saveId, it.rawSerial, it.features)
            }
        } catch (e: SigilException) {
            // Sigil also says IO of a file too short to be a game of [platform], which reads fine.
            if (e.code == SigilException.IO) readEnds(path)
            null
        }

    /** Reads the first and last byte of the file at [path], which throws when it really can't be read. */
    private fun readEnds(path: String) {
        RandomAccessFile(path, "r").use { file ->
            file.read()
            file.seek(maxOf(file.length() - 1, 0))
            file.read()
        }
    }
}
