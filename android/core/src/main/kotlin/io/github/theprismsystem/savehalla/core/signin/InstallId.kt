package io.github.theprismsystem.savehalla.core.signin

import java.security.MessageDigest
import java.util.UUID

/**
 * The ID SaveHalla signs in to RomM with. RomM keeps one device per ID, so an ID made from
 * Android's ID for this app stays the same device after a reinstall. Only its hash leaves the device.
 */
object InstallId {
    fun from(androidId: String?): String =
        if (androidId.isNullOrBlank()) {
            UUID.randomUUID().toString()
        } else {
            MessageDigest
                .getInstance("SHA-256")
                .digest("savehalla:$androidId".toByteArray())
                .joinToString("") { "%02x".format(it) }
        }
}
