package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.romm.DeviceCode
import okhttp3.HttpUrl

/** The page where the player approves this device: RomM takes the code from the link, so the link must carry it. */
object ApprovalLink {
    fun of(
        server: HttpUrl,
        code: DeviceCode,
    ): String = server.resolve(code.verificationPathComplete)?.toString() ?: code.verificationPathComplete
}
