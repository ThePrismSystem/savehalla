package io.github.theprismsystem.savehalla.core.library

import kotlinx.serialization.Serializable

/** What sigil read from a game file, kept so it doesn't have to be read again. */
@Serializable
data class GameIdentity(
    val platform: String,
    val titleId: String,
    val saveId: String,
    val rawSerial: String,
    val features: Int,
    /** A Switch update or DLC, which has the ID of the game it is for. */
    val addOn: Boolean = false,
)
