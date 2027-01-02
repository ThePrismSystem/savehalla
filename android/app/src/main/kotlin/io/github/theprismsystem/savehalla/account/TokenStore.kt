package io.github.theprismsystem.savehalla.account

/** Where the RomM token is kept. On the device this is [TokenVault]. */
interface TokenStore {
    /**
     * Gets [token] ready and gives what puts it in place of the one kept so far. Throws an IOException when this
     * device can't keep it, with the one from before still in place.
     */
    fun seal(token: String): () -> Unit

    fun save(token: String) = seal(token)()

    fun load(): String?

    fun clear()
}
