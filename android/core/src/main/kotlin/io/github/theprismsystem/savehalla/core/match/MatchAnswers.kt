package io.github.theprismsystem.savehalla.core.match

import kotlinx.serialization.Serializable

/** What the player said when asked which RomM game a file is: a ROM ID, or null for "It's not in RomM". */
@Serializable
data class MatchAnswers(
    val byPath: Map<String, Int?> = emptyMap(),
) {
    /** The player's answer for [path]: a RomM game ID, or null for a game RomM doesn't have. */
    fun with(
        path: String,
        romId: Int?,
    ) = copy(byPath = byPath + (path to romId))

    /** As [with], for a file picked over others the player said were [romId] before; those are matched afresh. */
    fun insteadOfOthers(
        path: String,
        romId: Int?,
    ) = copy(byPath = byPath.filterValues { romId == null || it != romId }).with(path, romId)
}
