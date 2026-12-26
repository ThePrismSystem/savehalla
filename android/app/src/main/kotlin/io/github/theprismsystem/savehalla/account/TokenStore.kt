package io.github.theprismsystem.savehalla.account

/** Where the RomM token is kept. On the device this is [TokenVault]. */
interface TokenStore {
    fun save(token: String)

    fun load(): String?

    fun clear()
}
