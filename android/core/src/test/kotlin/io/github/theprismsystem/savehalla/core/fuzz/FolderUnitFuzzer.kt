package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.definitions.PackedSaves
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import java.io.File
import java.io.IOException

/**
 * Jazzer's target for an Xbox save as RomM sends it. The input is any bytes. They either are a zip
 * of the game's own two folders or are refused with an IOException.
 */
object FolderUnitFuzzer {
    const val SAVE_ID = "4d530064"
    private val files =
        PackedSaves(
            listOf("UDATA/{save_id}/", "TDATA/{save_id}/"),
            lowerCase = true,
        ).of(GameIdentity("xbox", "4D530064", SAVE_ID, "", 0))
    private val unit = File.createTempFile("unit", ".zip").apply { deleteOnExit() }

    @JvmStatic
    fun fuzzerTestOneInput(input: ByteArray) {
        unit.writeBytes(input)
        val entries =
            try {
                FolderUnit.read(unit, files)
            } catch (_: IOException) {
                return
            }
        val outside = entries.map { it.name }.filterNot { it in files.among(listOf(it)) }
        check(outside.isEmpty()) { "read files outside the game's folders: $outside" }
        check(entries.none { ".." in it.name.split('/') }) { "read a file that leads out of its folder" }
    }
}
