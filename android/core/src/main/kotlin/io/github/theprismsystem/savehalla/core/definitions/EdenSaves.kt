package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.files.Walked

/**
 * Eden's newer save folders, `account/<user ID>/<title ID>/0` and `device/<title ID>/0` in `user/save`. Eden
 * uses one in place of the older folder whenever it's there (savedata_factory.cpp GetFutureSaveDataPath).
 */
object EdenSaves {
    const val SAVES = "nand/user/save"
    const val ACCOUNTS = "account"
    const val DEVICES = "device"
    private const val OLD = "$SAVES/0000000000000000"
    private const val NOBODY = "00000000000000000000000000000000"
    private val ACCOUNT_SAVE = Regex("([0-9a-fA-F]{32})/([0-9A-F]{16})/0")
    private val DEVICE_SAVE = Regex("([0-9A-F]{16})/0")

    /** How deep the folders in [ACCOUNTS] and [DEVICES] go. */
    const val DEPTH = 3

    /** The older folders the newer ones, listed in [accounts] and [devices], stand for; [saves] is `user/save`. */
    fun redirects(
        saves: String,
        accounts: Walked?,
        devices: Walked?,
    ): Map<String, String> =
        accounts.saves(ACCOUNT_SAVE).associate { save ->
            val (user, title) = save.destructured
            // The older folder has the ID's bytes the other way round.
            "$OLD/${user.uppercase().chunked(2).reversed().joinToString("")}/$title" to
                "$saves/$ACCOUNTS/${save.value}"
        } +
            devices.saves(DEVICE_SAVE).associate { save ->
                "$OLD/$NOBODY/${save.groupValues[1]}" to "$saves/$DEVICES/${save.value}"
            }

    private fun Walked?.saves(pattern: Regex): List<MatchResult> =
        this
            ?.entries
            .orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { pattern.matchEntire(it.path) }
}
