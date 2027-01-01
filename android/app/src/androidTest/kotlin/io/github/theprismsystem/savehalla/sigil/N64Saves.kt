package io.github.theprismsystem.savehalla.sigil

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.N64Rom

private const val SRAM = 0x8000

/** Made-up hashes of the game [of]. */
internal fun n64(of: GameIdentity) =
    N64Rom("GAME ${of.titleId}", "%032x".format(of.hashCode()), "%064x".format(of.hashCode()))

/** SRAM as the console reads it. */
internal fun n64Sram(fill: Byte) = ByteArray(SRAM) { (fill * 4 + it % 4).toByte() }
