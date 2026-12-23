package io.github.theprismsystem.savehalla.account

/** Where the RomM token is kept; [TokenVault] on the device. */
interface TokenStore {
    fun save(token: String)

    fun load(): String?

    fun clear()
}
