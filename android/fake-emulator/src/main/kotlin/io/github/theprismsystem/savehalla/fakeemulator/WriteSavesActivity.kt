package io.github.theprismsystem.savehalla.fakeemulator

import android.app.Activity
import android.os.Bundle
import java.io.File

/**
 * Writes a memory card save and a save state for the test game, GSHE01, where Dolphin keeps them
 * under its Android/data folder, with new bytes each time, then closes. Like a game loading its
 * save, it first copies the save it found to loaded/, a folder SaveHalla doesn't sync.
 */
class WriteSavesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = requireNotNull(getExternalFilesDir(null)) { "no external files folder" }
        val stamp = System.currentTimeMillis().toString().toByteArray()
        val save = File(root, "GC/USA/Card A/01-GSHE-SaveHalla.gci")
        if (save.isFile) write(File(root, "loaded/${save.name}"), save.readBytes())
        write(save, gci(stamp))
        write(File(root, "StateSaves/GSHE01.s01"), stamp + ByteArray(STATE_BYTES))
        finish()
    }

    private fun write(
        file: File,
        bytes: ByteArray,
    ) {
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    /** A one-block GCI file: the 64-byte directory entry for GSHE01, then the block, starting with [stamp]. */
    private fun gci(stamp: ByteArray): ByteArray {
        val bytes = ByteArray(ENTRY_BYTES + BLOCK_BYTES)
        "GSHE01".toByteArray().copyInto(bytes)
        "SaveHalla".toByteArray().copyInto(bytes, FILE_NAME_AT)
        bytes[BLOCK_COUNT_AT + 1] = 1
        stamp.copyInto(bytes, ENTRY_BYTES)
        return bytes
    }

    private companion object {
        const val ENTRY_BYTES = 0x40
        const val BLOCK_BYTES = 0x2000
        const val FILE_NAME_AT = 0x08
        const val BLOCK_COUNT_AT = 0x38
        const val STATE_BYTES = 4096
    }
}
