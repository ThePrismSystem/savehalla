package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.romm.DeviceCode
import okhttp3.HttpUrl

/** The page where the player approves this device: RomM takes the code from the link, so the link must carry it. */
object ApprovalLink {
    fun of(
        server: HttpUrl,
        code: DeviceCode,
    ): String {
        val link = server.resolve(code.verificationPathComplete)
        return if (link == null) code.verificationPathComplete else link.toString()
    }
}
