package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.SaveName
import io.github.theprismsystem.savehalla.core.library.GameReader

/** How many games are read between two writes of the library. */
private const val SAVE_EVERY = 20

/**
 * Reads what [definition] names its saves from, when that takes the full game, as with Gopher64. The library keeps it,
 * so this reads each game once. Tells [step] how far it is.
 */
internal fun SyncStores.readN64Names(
    definition: EmulatorDefinition,
    reader: GameReader,
    step: (SyncStep) -> Unit,
) {
    if (definition.fileSaves?.name != SaveName.N64_HASH) return
    val shelf = GameShelf(library, reader, definition)
    val unread = shelf.all.filter { it.n64 == null }
    unread.withIndex().chunked(SAVE_EVERY).forEach { some ->
        some.forEach { (index, game) ->
            step(SyncStep.Finding(index, unread.size))
            shelf.keep(game, reader.withN64(game))
        }
        shelf.save()
    }
}
