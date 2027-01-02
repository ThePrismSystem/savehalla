package io.github.theprismsystem.savehalla.core.emulators

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Android emulators that SaveHalla can name but doesn't support, from the player catalog of
 * https://github.com/ThePrismSystem/muninn (MIT, same author).
 */
object EmulatorCatalog {
    @Serializable
    private data class Player(
        val id: String,
        val name: String,
        val packages: List<String>,
    )

    fun names(): Map<String, String> {
        val text =
            requireNotNull(EmulatorCatalog::class.java.getResource("/emulators/catalog.json")) {
                "emulators/catalog.json is missing"
            }.readText()
        return Json
            .decodeFromString(ListSerializer(Player.serializer()), text)
            .flatMap { player ->
                player.packages.map { it to player.name }
            }.toMap()
    }
}
