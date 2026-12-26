package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.xbox.XboxSaveUnit
import java.io.File
import java.io.IOException

/**
 * Jazzer's target for an Xbox save as RomM sends it. The input is any bytes. They either are a zip
 * of the game's own two folders or are refused with an IOException.
 */
object XboxUnitFuzzer {
    const val SAVE_ID = "4d530064"
    private val unit = File.createTempFile("unit", ".zip").apply { deleteOnExit() }

    @JvmStatic
    fun fuzzerTestOneInput(input: ByteArray) {
        unit.writeBytes(input)
        val entries =
            try {
                XboxSaveUnit.read(unit, SAVE_ID)
            } catch (_: IOException) {
                return
            }
        val outside = entries.map { it.name }.filterNot { it in XboxSaveUnit.members(listOf(it), SAVE_ID) }
        check(outside.isEmpty()) { "read files outside the game's folders: $outside" }
        check(entries.none { ".." in it.name.split('/') }) { "read a file that leads out of its folder" }
    }
}
