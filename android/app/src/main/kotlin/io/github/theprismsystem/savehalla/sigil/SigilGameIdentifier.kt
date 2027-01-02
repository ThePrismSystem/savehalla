package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.Sigil
import com.nendo.sigil.SigilException
import com.nendo.sigil.SigilResult
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.library.GameIdentifier
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.GameKeys
import java.io.RandomAccessFile

@DeviceOnly
class SigilGameIdentifier(
    private val keys: GameKeys = GameKeys(),
) : GameIdentifier {
    /** The number after sigil's version goes up when this reads more than before. */
    override val version: String get() = "${Sigil.version()}+1"

    override fun identify(
        path: String,
        platform: String?,
    ): GameIdentity? =
        try {
            Sigil.extractOrThrow(path, platform, prodKeysText = keys.header?.toByteArray()).let {
                val addOn = it.switchContentType in ADD_ONS
                GameIdentity(it.platformSlug, it.titleId, it.saveId, it.rawSerial, it.features, addOn)
                    // Sigil reads the memory of a Mega Drive cartridge, which names no game.
                    .takeUnless { game -> game.platform == MEGA_DRIVE }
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

    private companion object {
        const val MEGA_DRIVE = "genesis"
        val ADD_ONS = setOf(SigilResult.SwitchContentType.Patch, SigilResult.SwitchContentType.Addon)
    }
}
