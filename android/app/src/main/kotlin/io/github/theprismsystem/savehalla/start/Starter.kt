package io.github.theprismsystem.savehalla.start

/** One way of running the helper's start command as root. */
interface Starter {
    val id: String

    /** Whether this way exists on this device, without asking the player anything. */
    suspend fun available(): Boolean

    suspend fun start(command: String): StartResult

    /** Cleans up once the helper runs, whoever started it. */
    suspend fun started() = Unit
}

sealed interface StartResult {
    data object Sent : StartResult

    /** The root manager said no. */
    data object Denied : StartResult

    /** The player starts the helper by running the file at [path] from the firmware's menu. */
    data class NeedsPlayer(
        val path: String,
    ) : StartResult

    data class Failed(
        val reason: String,
    ) : StartResult
}
