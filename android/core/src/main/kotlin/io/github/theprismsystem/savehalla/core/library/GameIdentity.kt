package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.TitleIds
import kotlinx.serialization.Serializable

/** What sigil read from a game file, kept so it doesn't have to be read again. */
@Serializable
data class GameIdentity(
    val platform: String,
    val titleId: String,
    val saveId: String,
    val rawSerial: String,
    val features: Int,
    /** Whether sigil could read that it's a Switch update or DLC, which takes the console's keys. */
    val addOn: Boolean = false,
    /** The two letters after the ID of a GameCube or Wii disc. A mod can have the ID of its game, but other letters. */
    val maker: String? = null,
) {
    /** A Switch update or DLC. [titleId] is then that of the game it is for. */
    val isAddOn: Boolean get() = addOn || (PlatformSlugs.same(platform, "switch") && TitleIds.isOfAddOn(rawSerial))
}
