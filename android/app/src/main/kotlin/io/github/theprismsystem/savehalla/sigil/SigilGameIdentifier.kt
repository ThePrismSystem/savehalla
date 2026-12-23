package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.Sigil
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.library.GameIdentifier
import io.github.theprismsystem.savehalla.core.library.GameIdentity

@DeviceOnly
class SigilGameIdentifier : GameIdentifier {
    override fun identify(
        path: String,
        platform: String?,
    ): GameIdentity? =
        Sigil.extract(path, platform)?.let {
            GameIdentity(it.platformSlug, it.titleId, it.saveId, it.rawSerial, it.features)
        }
}
